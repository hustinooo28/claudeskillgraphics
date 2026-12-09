package app.bitz

import app.bitz.update.Updater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun newerVersions() {
        assertTrue(Updater.newer("1.0.1", "1.0.0"))
        assertTrue(Updater.newer("1.10.0", "1.9.9"))
        assertTrue(Updater.newer("2.0", "1.99.99"))
        assertFalse(Updater.newer("1.0.0", "1.0.0"))
        assertFalse(Updater.newer("1.0", "1.0.0"))
        assertFalse(Updater.newer("0.9.9", "1.0.0"))
    }

    @Test fun manifest() {
        val r = Updater.fromManifest("""{"version":"1.2.0","apk":"https://example.com/bitz.apk","sha256":"abc","notes":"x"}""")!!
        assertTrue(r.version == "1.2.0" && r.sha == "abc" && r.apkUrl.startsWith("https://"))
        assertTrue(Updater.fromManifest("""{"version":"1.2.0","apk":"http://insecure/bitz.apk"}""") == null)
    }

    @Test fun checksumFile() {
        val h = "6100bfaf644b0483bb450aea0900d04b48e35d2b9dbc2304b4c44b55a3471ae0"
        assertTrue(Updater.expectedSha("$h  bitz.apk\n") == h)
        assertTrue(Updater.expectedSha(h.uppercase()) == h)
        assertTrue(Updater.expectedSha("not a hash") == null)
        assertTrue(Updater.expectedSha("") == null)
    }

    @Test fun fileHash() {
        val f = java.io.File.createTempFile("bitz", ".bin").apply { writeText("abc"); deleteOnExit() }
        assertTrue(Updater.sha256(f) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }
}
