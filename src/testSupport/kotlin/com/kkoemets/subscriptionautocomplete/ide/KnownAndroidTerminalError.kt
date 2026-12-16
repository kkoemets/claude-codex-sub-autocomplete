package com.kkoemets.subscriptionautocomplete.ide

import java.nio.file.Path
import java.security.MessageDigest

/** A stock Reworked-terminal/C++ caret-listener defect, reproduced with the plugin absent.
 * This build reaches it from two completion entry points and logs each once per session,
 * but saves only the first to disk. The stock IDE behaves identically.
 * The exception expires on a build/runtime/stack change; unmatched records remain blocking.
 */
internal object KnownAndroidTerminalError {
  const val BUILD = "AI-262.10968.63.2622.16730706"
  private val startup = Regex(
    """(?m)^\d{4}-\d{2}-\d{2} [\d:,]+\s+\[\s*\d+]\s+INFO - #c\.i\.p\.i\.b\.AppStarter - IDE: Android Studio \(build #(AI-[\d.]+), [^\r\n]+\)$""",
  )
  private val header = Regex(
    """^\d{4}-\d{2}-\d{2} [\d:,]+\s+\[\s*(\d+)]\s+SEVERE - #c\.i\.u\.EventDispatcher - """,
  )
  private val generatedProxy = Regex("""\${'$'}Proxy\d+""")
  private val metadata = listOf(
    "Android Studio Rabbit 2 | 2026.2.2  Build #$BUILD",
    "JDK: 25.0.4; VM: OpenJDK 64-Bit Server VM; Vendor: JetBrains s.r.o.",
    "OS: Mac OS X",
  )

  /** Complete message and stack of each entry point: resumed typing wait, then typing flow. */
  private val stacks = setOf(
    "5de9cc9f103dc1269bfb60b087225bd351f01c637dfd9781e2b2040460748b17",
    "e73258474bca3eccd6f419a4d1d8f21b7d35c4cc4e20e07ca61e5eba493109b0",
  )

  fun acceptedRecords(
    mainLog: Path,
    mainLogText: String,
    expectedBuild: String?,
    nonPluginErrors: List<IdeRuntimeError>,
  ): List<IdeRuntimeError> {
    if (expectedBuild != BUILD ||
      startup.findAll(mainLogText).map { it.groupValues[1] }.toList() != listOf(BUILD)) return emptyList()
    val records = nonPluginErrors.filter { it.file == mainLog }
    val bundles = records.windowed(5).filter { bundle ->
      val bodies = bundle.map { it.body() ?: return@filter false }
      val ticks = bundle.map { header.find(it.text)!!.groupValues[1].toLong() }
      digest(bodies[0]) in stacks &&
        bodies.subList(1, 4) == metadata &&
        bodies[4] in setOf("Last Action:", "Last Action: InsertInlineCompletionAction") &&
        ticks.zipWithNext().all { (a, b) -> b >= a } && ticks.last() - ticks.first() <= 100 &&
        bundle.zipWithNext().all { (a, b) -> a.line + a.text.lineSequence().count() == b.line }
    }.distinctBy { digest(it.first().body()!!) }
    // Require the saved trace of the first incident. A repeated stack, an orphan, an extra
    // copy, plugin blame, a cause/suppressed exception or any changed frame stays blocking.
    val first = bundles.firstOrNull()?.first()?.body() ?: return emptyList()
    val message = first.substringBefore("\n\n")
    val expectedSaved = normalize("${first.substringAfter("\n\n").trimEnd()}\n\n$message")
    val saved = nonPluginErrors.firstOrNull { record ->
      record.file.fileName.toString() == "stacktrace.txt" &&
        record.file.parent.parent == mainLog.parent.resolve("errors") &&
        Regex("error-\\d+").matches(record.file.parent.fileName.toString()) &&
        normalize(record.text) == expectedSaved
    } ?: return emptyList()
    return bundles.flatten() + saved
  }

  private fun IdeRuntimeError.body(): String? = header.find(text)?.let { text.substring(it.range.last + 1) }

  private fun normalize(text: String): String = generatedProxy.replace(text.trimEnd()) { "\$Proxy" }

  private fun digest(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(normalize(text).toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }
}
