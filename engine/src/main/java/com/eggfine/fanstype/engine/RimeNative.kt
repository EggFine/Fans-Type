package com.eggfine.fanstype.engine

/** The functions of engine/native/jni.cc. A handle comes from [open]; use it from one thread at a time. */
internal object RimeNative {
    init {
        System.loadLibrary("fanstype")
    }

    /**
     * Returns 0 when the dictionary cannot be loaded. [schema] is that of a [Spelling], [fuzzy] has one bit for each
     * [FuzzyPinyin], and [scheme] is the [DoublePinyin] for [Spelling.CUSTOM].
     */
    @JvmStatic external fun open(sharedDir: String, userDir: String, schema: String, fuzzy: Int, scheme: String): Long
    @JvmStatic external fun close(handle: Long)
    @JvmStatic external fun process(handle: Long, key: Int): Boolean

    /** See [InputEngine.endsWord]. */
    @JvmStatic external fun ends(handle: Long, key: Int): Boolean
    @JvmStatic external fun select(handle: Long, index: Int)
    @JvmStatic external fun isLearned(handle: Long, index: Int): Boolean
    @JvmStatic external fun forget(handle: Long, index: Int)

    /** The two parts of a [Pin], or nothing, each followed by a zero byte. [setPins] takes any number of them like that. */
    @JvmStatic external fun pinAt(handle: Long, index: Int): ByteArray
    @JvmStatic external fun setPins(handle: Long, pins: ByteArray)
    @JvmStatic external fun pickReading(handle: Long, index: Int)
    @JvmStatic external fun commit(handle: Long)
    @JvmStatic external fun clear(handle: Long)
    @JvmStatic external fun setPrivate(handle: Long, isPrivate: Boolean)
    @JvmStatic external fun setTraditional(handle: Long, isTraditional: Boolean)
    @JvmStatic external fun flush(handle: Long)

    /** The one function that may be called while another thread uses the handle. Empty when the words cannot be read. */
    @JvmStatic external fun words(handle: Long): ByteArray

    /** Commit, composition and up to [count] candidates, each followed by a zero byte. */
    @JvmStatic external fun output(handle: Long, count: Int): ByteArray
    @JvmStatic external fun readings(handle: Long): ByteArray
    @JvmStatic external fun candidates(handle: Long, from: Int, count: Int): ByteArray
}
