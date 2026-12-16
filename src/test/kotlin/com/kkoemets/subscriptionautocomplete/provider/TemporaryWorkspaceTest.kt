package com.kkoemets.subscriptionautocomplete.provider

import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TemporaryWorkspaceTest {
  @Test
  fun `cancelled request still waits for a briefly locked workspace`() {
    val workspace = Files.createTempDirectory("workspace-lock-test-")
    val release = lock(workspace)
    val unlocker = thread { Thread.sleep(300); release() }
    Thread.currentThread().interrupt()
    TemporaryWorkspace.delete(workspace)
    assertTrue(Thread.interrupted(), "Cancellation must stay visible to the caller")
    unlocker.join()
    assertFalse(Files.exists(workspace), "Temporary provider workspace leaked")
  }

  @Test
  fun `workspace that stays locked does not block the request forever`() {
    val workspace = Files.createTempDirectory("workspace-lock-test-")
    val release = lock(workspace)
    val started = System.nanoTime()
    TemporaryWorkspace.delete(workspace)
    assertTrue(System.nanoTime() - started < 5_000_000_000L)
    assertTrue(Files.exists(workspace))
    release()
    TemporaryWorkspace.delete(workspace)
    assertFalse(Files.exists(workspace))
  }

  /** Makes deletion fail the way a dying process does on Windows, until the returned action runs. */
  private fun lock(workspace: Path): () -> Unit {
    val nested = Files.createDirectory(workspace.resolve("nested"))
    val file = Files.writeString(nested.resolve("settings.json"), "{}")
    if (FakeClaudeFixture.WINDOWS) {
      val handle = RandomAccessFile(file.toFile(), "rw")
      return handle::close
    }
    Files.setPosixFilePermissions(nested, PosixFilePermissions.fromString("r-x------"))
    return { Files.setPosixFilePermissions(nested, PosixFilePermissions.fromString("rwx------")) }
  }
}
