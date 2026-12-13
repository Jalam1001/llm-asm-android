package com.jalam.asmllm

data class ModelSpec(
    val id: String,
    val title: String,
    val fileName: String,
    val url: String,
    val approxBytes: Long,
    val summary: String,
)

object Models {
    val qwen06 = ModelSpec(
        id = "qwen3-0.6b",
        title = "Qwen3 0.6B",
        fileName = "Qwen3-0.6B-Q8_0.gguf",
        url = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf",
        approxBytes = 639_446_688L,
        summary = "Best choice on a phone. About 640 MB, and quicker to answer.",
    )

    val qwen17 = ModelSpec(
        id = "qwen3-1.7b",
        title = "Qwen3 1.7B",
        fileName = "Qwen3-1.7B-Q8_0.gguf",
        url = "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q8_0.gguf",
        approxBytes = 1_834_426_016L,
        summary = "Optional larger model. Slower, and it needs about 1.8 GB of free space.",
    )

    val all = listOf(qwen06, qwen17)

    fun byId(id: String): ModelSpec = all.firstOrNull { it.id == id } ?: qwen06
}
