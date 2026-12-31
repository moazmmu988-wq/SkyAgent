package com.skyagent

/**
 * The models the app offers, with what each one costs in storage and what it is
 * for. The first entry is the one this build is tuned for; the picker is still
 * there for a GGUF someone already has on the phone.
 */
data class ModelOption(
    val id: String,
    val fileName: String,
    val title: String,
    val sizeBytes: Long,
    val sha256: String,
    val license: String,
    val note: String,
    val url: String,
    /** "Recommended" or "Heavier option": what the list is steering a first-time user towards. */
    val tag: String,
) {
    /**
     * What the phone has to have free before this can load: the weights plus the
     * room a context of a few thousand tokens needs on top of them.
     */
    val ramBytes: Long get() = sizeBytes + CONTEXT_OVERHEAD
}

private const val CONTEXT_OVERHEAD = 512L * 1024 * 1024

object ModelCatalog {
    val options: List<ModelOption> = listOf(
        ModelOption(
            id = "andy-v2-q4",
            fileName = "andy-select-v2-2b-Q4_K_M.gguf",
            title = "Andy-Select v2 2B · Q4_K_M",
            sizeBytes = 1_274_396_384L,
            sha256 = "afb36dcb994073a2009763c6964f4055e7db576922f7e32249170cb106a6441a",
            license = "Apache-2.0",
            note = "A 2B action picker built for this job: it chooses from the actions on " +
                "screen and says how sure it is. Trained on Android screens in general, not " +
                "on any one brand of phone.",
            url = "https://huggingface.co/corbanyax/andy-select-v2-2b-GGUF/resolve/main/" +
                "andy-select-v2-2b-Q4_K_M.gguf",
            tag = "Recommended",
        ),
        ModelOption(
            id = "andy-v2-bf16",
            fileName = "andy-select-v2-2b-BF16.gguf",
            title = "Andy-Select v2 2B · BF16",
            sizeBytes = 3_775_708_576L,
            sha256 = "6541218fe7fc67c325f46738cb7f6b4974918ad0ca3cd20ff709407414bacb89",
            license = "Apache-2.0",
            note = "The same model at full precision: sharper, three times the size. It needs " +
                "more free memory than a 6 GB phone usually has, so it will most likely refuse " +
                "to load here. It is offered because you asked for it, not because it fits.",
            url = "https://huggingface.co/corbanyax/andy-select-v2-2b-GGUF/resolve/main/" +
                "andy-select-v2-2b-BF16.gguf",
            tag = "Heavier option",
        ),
    )

    fun byId(id: String): ModelOption? = options.firstOrNull { it.id == id }
}
