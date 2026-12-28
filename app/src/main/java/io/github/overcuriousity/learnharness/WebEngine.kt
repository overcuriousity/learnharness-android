package io.github.overcuriousity.learnharness

/** LearnHarness needs styling features that came with Chrome 111. */
const val NEEDED_ENGINE = 111

/** Whether the web engine with this version, such as "143.0.7499.34", can show LearnHarness. */
fun isEngineNewEnough(version: String?): Boolean =
    (version?.substringBefore('.')?.toIntOrNull() ?: 0) >= NEEDED_ENGINE
