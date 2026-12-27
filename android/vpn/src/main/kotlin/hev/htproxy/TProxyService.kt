package hev.htproxy

/**
 * JNI bridge for official heiher/hev-socks5-tunnel (compiled by scripts/build-hevtun.sh
 * into vpn/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so).
 * Package name MUST remain `hev.htproxy` to match upstream JNI symbol exports.
 */
object TProxyService {
    @Volatile
    private var loaded: Boolean = false

    val isAvailable: Boolean
        get() = ensureLoaded()

    @JvmStatic
    external fun TProxyStartService(configPath: String, fd: Int)

    @JvmStatic
    external fun TProxyStopService()

    @JvmStatic
    external fun TProxyGetStats(): LongArray

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return runCatching {
            System.loadLibrary("hev-socks5-tunnel")
            loaded = true
            true
        }.getOrDefault(false)
    }
}
