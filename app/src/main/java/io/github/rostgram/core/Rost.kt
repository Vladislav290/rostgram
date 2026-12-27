package io.github.rostgram.core

/** The native part, written in Rust: see rust/src. A null means that it did not work. */
object Rost {
    init {
        // On a computer the tests give the path to the library themselves.
        val path = System.getProperty("rost")
        if (path != null && java.io.File(path).exists()) System.load(path) else System.loadLibrary("rost")
    }

    /** The key of a chat, 32 bytes. Takes a fifth of a second on purpose. */
    @JvmStatic external fun derive(phrase: String, chat: String): ByteArray?
    @JvmStatic external fun seal(key: ByteArray, data: ByteArray): String?
    @JvmStatic external fun unseal(key: ByteArray, text: String): ByteArray?
    @JvmStatic external fun fingerprint(key: ByteArray): String?

    /** The link without the parts that follow the person. */
    @JvmStatic external fun clean(link: String): String?

    /** Colours of an .attheme or a desktop palette: see theme.rs for the form of the answer. */
    @JvmStatic external fun theme(file: ByteArray): String?
}
