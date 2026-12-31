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
)

object ModelCatalog {
    val options: List<ModelOption> = listOf(
        ModelOption(
            id = "andy-v2-q4",
            fileName = "andy-select-v2-2b-Q4_K_M.gguf",
            title = "Andy-Select v2 2B · Q4_K_M",
            sizeBytes = 1_274_396_384L,
            sha256 = "afb36dcb994073a2009763c6964f4055e7db576922f7e32249170cb106a6441a",
            license = "Apache-2.0",
            note = "Default. A 2B action picker built for this job: it chooses from the " +
                "actions on screen and says how sure it is. Runs on the CPU in about a minute " +
                "a step on a phone like this.",
            url = "https://huggingface.co/corbanyax/andy-select-v2-2b-GGUF/resolve/main/" +
                "andy-select-v2-2b-Q4_K_M.gguf",
        ),
        ModelOption(
            id = "andy-v2-bf16",
            fileName = "andy-select-v2-2b-BF16.gguf",
            title = "Andy-Select v2 2B · BF16",
            sizeBytes = 3_775_708_576L,
            sha256 = "6541218fe7fc67c325f46738cb7f6b4974918ad0ca3cd20ff709407414bacb89",
            license = "Apache-2.0",
            note = "Same model without quantization: sharper, three times the size, and it " +
                "does not fit comfortably on a 6 GB phone.",
            url = "https://huggingface.co/corbanyax/andy-select-v2-2b-GGUF/resolve/main/" +
                "andy-select-v2-2b-BF16.gguf",
        ),
    )

    fun byId(id: String): ModelOption? = options.firstOrNull { it.id == id }
}
