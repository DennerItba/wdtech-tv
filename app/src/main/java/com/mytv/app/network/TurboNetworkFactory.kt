package com.mytv.app.network

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mytv.app.utils.AppSettings
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.concurrent.TimeUnit

object TurboNetworkFactory {

    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/100.0.4896.127 Safari/537.36 IPTVSmartersPro/3.1.5 VLC/3.0.18"
    private var cachedOkHttpClient: OkHttpClient? = null
    private var cachedVodOkHttpClient: OkHttpClient? = null
    private var lastDohState: Boolean? = null

    // DNS STB ativos e verificados para IPTV (Netflix, TV Antiga, V4)
    val STB_DNS_SERVERS = listOf(
        "173.208.207.156", // DNS STB (Netflix)
        "173.208.207.158", // DNS STB TV Antiga
        "173.208.207.157"  // DNS STB V4
    )

    // Resolvedor Turbo com IP Pinning instantâneo (0ms) e Fallback nos 4 DNS STB Oficiais
    class TurboStbDns(private val fallbackDns: Dns) : Dns {
        private val staticHosts: Map<String, List<InetAddress>> = mapOf(
            "reservacactosprogresso.help" to listOf(
                InetAddress.getByName("104.21.51.65"),
                InetAddress.getByName("172.67.223.152")
            ),
            "proxipalmeiraprogresso.help" to listOf(
                InetAddress.getByName("104.21.25.122"),
                InetAddress.getByName("172.67.134.56")
            ),
            "cdn9.my" to listOf(
                InetAddress.getByName("104.21.67.27"),
                InetAddress.getByName("172.67.211.148")
            )
        )

        private fun queryUdpDns(domain: String, serverIp: String): List<InetAddress> {
            val sock = java.net.DatagramSocket()
            sock.soTimeout = 1500
            return try {
                val serverAddr = java.net.InetAddress.getByName(serverIp)
                val out = java.io.ByteArrayOutputStream()
                val dos = java.io.DataOutputStream(out)
                // Header: ID=1, Flags=0x0100 (RD), QDCOUNT=1
                dos.writeShort(0x0001)
                dos.writeShort(0x0100)
                dos.writeShort(0x0001)
                dos.writeShort(0x0000)
                dos.writeShort(0x0000)
                dos.writeShort(0x0000)
                for (part in domain.split(".")) {
                    val bytes = part.toByteArray(Charsets.US_ASCII)
                    dos.writeByte(bytes.size)
                    dos.write(bytes)
                }
                dos.writeByte(0)
                dos.writeShort(0x0001) // Type A
                dos.writeShort(0x0001) // Class IN
                dos.flush()

                val queryBytes = out.toByteArray()
                val packet = java.net.DatagramPacket(queryBytes, queryBytes.size, serverAddr, 53)
                sock.send(packet)

                val buffer = ByteArray(1024)
                val respPacket = java.net.DatagramPacket(buffer, buffer.size)
                sock.receive(respPacket)

                val resp = respPacket.data
                val ancount = ((resp[6].toInt() and 0xFF) shl 8) or (resp[7].toInt() and 0xFF)
                if (ancount == 0) return emptyList()

                var idx = 12
                while (idx < respPacket.length && resp[idx].toInt() != 0) {
                    idx += (resp[idx].toInt() and 0xFF) + 1
                }
                idx += 5

                val result = mutableListOf<InetAddress>()
                for (i in 0 until ancount) {
                    if (idx >= respPacket.length) break
                    if ((resp[idx].toInt() and 0xC0) == 0xC0) {
                        idx += 2
                    } else {
                        while (idx < respPacket.length && resp[idx].toInt() != 0) {
                            idx += (resp[idx].toInt() and 0xFF) + 1
                        }
                        idx += 1
                    }
                    if (idx + 10 > respPacket.length) break
                    val atype = ((resp[idx].toInt() and 0xFF) shl 8) or (resp[idx + 1].toInt() and 0xFF)
                    val rdlen = ((resp[idx + 8].toInt() and 0xFF) shl 8) or (resp[idx + 9].toInt() and 0xFF)
                    idx += 10
                    if (atype == 1 && rdlen == 4 && idx + 4 <= respPacket.length) {
                        val ipBytes = ByteArray(4)
                        System.arraycopy(resp, idx, ipBytes, 0, 4)
                        result.add(java.net.InetAddress.getByAddress(ipBytes))
                    }
                    idx += rdlen
                }
                result
            } catch (_: Throwable) {
                emptyList()
            } finally {
                sock.close()
            }
        }

        override fun lookup(hostname: String): List<InetAddress> {
            val key = hostname.lowercase()
            staticHosts[key]?.let { return it }

            // 1) DnsOverHttps (Cloudflare 1.1.1.1)
            try {
                val dohRes = fallbackDns.lookup(hostname)
                if (dohRes.isNotEmpty()) return dohRes
            } catch (_: Exception) {}

            // 2) UDP direto nos 4 Servidores DNS STB Oficiais (Anti-Bloqueio de Operadora)
            for (stbIp in STB_DNS_SERVERS) {
                try {
                    val resolved = queryUdpDns(hostname, stbIp)
                    if (resolved.isNotEmpty()) return resolved
                } catch (_: Exception) {}
            }

            // 3) Fallback final no DNS do sistema
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    @Synchronized
    fun getOkHttpClient(context: Context): OkHttpClient {
        val useTurboDoh = AppSettings.isTurboDohEnabled(context)
        if (cachedOkHttpClient != null && lastDohState == useTurboDoh) {
            return cachedOkHttpClient!!
        }

        // Pool de conexões otimizado para streaming contínuo sem reabertura de sockets
        val pool = ConnectionPool(32, 5, TimeUnit.MINUTES)

        // Timeouts calibrados (10s conexão / 25s leitura) para evitar corte prematuro em horários de pico nos balanceadores
        val clientBuilder = OkHttpClient.Builder()
            .connectionPool(pool)
            .connectTimeout(10_000, TimeUnit.MILLISECONDS)
            .readTimeout(25_000, TimeUnit.MILLISECONDS)
            .writeTimeout(10_000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)

        try {
            // Bootstrap com servidores DNS STB oficiais + Anycast Cloudflare/Google
            val bootstrapHosts = mutableListOf<InetAddress>()
            for (ip in STB_DNS_SERVERS) {
                try { bootstrapHosts.add(InetAddress.getByName(ip)) } catch (_: Exception) {}
            }
            bootstrapHosts.add(InetAddress.getByName("1.1.1.1"))
            bootstrapHosts.add(InetAddress.getByName("1.0.0.1"))
            bootstrapHosts.add(InetAddress.getByName("8.8.8.8"))
            bootstrapHosts.add(InetAddress.getByName("8.8.4.4"))

            val bootstrapClient = OkHttpClient.Builder()
                .connectTimeout(3000, TimeUnit.MILLISECONDS)
                .readTimeout(3000, TimeUnit.MILLISECONDS)
                .build()

            val cloudflareDoh = DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://1.1.1.1/dns-query".toHttpUrl())
                .bootstrapDnsHosts(bootstrapHosts)
                .includeIPv6(false) // TV Boxes operam com máxima estabilidade em IPv4
                .post(true)
                .build()

            clientBuilder.dns(TurboStbDns(cloudflareDoh))
            android.util.Log.i("WDTECH_TURBO", "Turbo Network: DNS STB + DoH ativado com sucesso!")
        } catch (e: Exception) {
            android.util.Log.w("WDTECH_TURBO", "Falha ao inicializar DoH, usando TurboStbDns(Dns.SYSTEM): ${e.message}")
            clientBuilder.dns(TurboStbDns(Dns.SYSTEM))
        }

        val client = clientBuilder.build()
        cachedOkHttpClient = client
        lastDohState = useTurboDoh
        return client
    }

    @Synchronized
    fun getVodOkHttpClient(context: Context): OkHttpClient {
        val base = getOkHttpClient(context)
        cachedVodOkHttpClient?.let { return it }
        val vodClient = base.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        cachedVodOkHttpClient = vodClient
        return vodClient
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val client = getOkHttpClient(context)
        val okHttpFactory = OkHttpDataSource.Factory(client)
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "Connection" to "keep-alive",
                    "Icy-MetaData" to "1"
                )
            )

        return DefaultDataSource.Factory(context, okHttpFactory)
    }

    /**
     * DataSource dedicado para Filmes e Séries (MP4/MKV via HTTP 206 Range / Cloudflare Workers):
     * - Timeouts amplos (12s conexão / 30s leitura) evitando desconexões no meio do filme
     * - Sem cabeçalho Icy-MetaData (que pode ser rejeitado por CDNs de VOD)
     */
    fun createVodDataSourceFactory(context: Context): DataSource.Factory {
        val client = getVodOkHttpClient(context)
        val okHttpFactory = OkHttpDataSource.Factory(client)
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "Connection" to "keep-alive"
                )
            )

        return DefaultDataSource.Factory(context, okHttpFactory)
    }

    fun invalidateClient() {
        cachedOkHttpClient = null
        cachedVodOkHttpClient = null
        lastDohState = null
    }
}
