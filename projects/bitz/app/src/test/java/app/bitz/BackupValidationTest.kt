package app.bitz

import app.bitz.data.Repo
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupValidationTest {
    private fun check(s: String) = Repo.validateBackup(Json.parseToJsonElement(s))

    @Test fun acceptsNormalBackup() {
        check("""{"accounts":[{"id":"a","name":"GCash","balance":1520.5}],"txns":[]}""")
    }

    @Test fun rejectsHugeNumbers() {
        assertThrows(IllegalArgumentException::class.java) { check("""{"accounts":[{"balance":1e300}]}""") }
    }

    @Test fun rejectsOversizedStrings() {
        assertThrows(IllegalArgumentException::class.java) { check("""{"note":"${"x".repeat(5000)}"}""") }
    }
}
