package com.kkoemets.subscriptionautocomplete.provider

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator

object TemporaryWorkspace {
  fun <T> use(block: (Path) -> T): T {
    val directory = Files.createTempDirectory("subscription-autocomplete-")
    return try {
      block(directory)
    } finally {
      delete(directory)
    }
  }

  /**
   * Removes a provider workspace, which can hold the request's prompt files.
   *
   * Windows refuses to delete a directory while a just-terminated process still holds it as its
   * working directory, so a failed attempt is retried briefly instead of leaving the files behind.
   * This also holds for a cancelled request, whose thread is already interrupted.
   */
  internal fun delete(directory: Path) {
    ProcessRunner.waitUninterruptibly(DELETE_TIMEOUT_MILLIS) { deleteTree(directory) }
  }

  private fun deleteTree(directory: Path): Boolean = try {
    if (Files.exists(directory)) {
      Files.walk(directory).use { paths ->
        paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
      }
    }
    true
  } catch (_: IOException) {
    false
  } catch (_: java.io.UncheckedIOException) {
    false
  }

  private const val DELETE_TIMEOUT_MILLIS = 1_000L
}
