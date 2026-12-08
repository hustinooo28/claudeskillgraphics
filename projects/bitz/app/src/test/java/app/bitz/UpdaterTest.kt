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
}
