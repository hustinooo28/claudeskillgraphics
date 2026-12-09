package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class MigrationTest {
    @Test fun walletsBecomeTheJar() {
        val old = AppData(schema = 1, accounts = listOf(
            Account(name = "Cash", kind = AccountKind.CASH, balance = 1500.0),
            Account(name = "E-wallet", kind = AccountKind.EWALLET, balance = 2500.0),
            Account(name = "Pay later", kind = AccountKind.CREDIT, balance = 9000.0),
        ))
        val m = Repo.migrate(old)
        assertEquals(3, m.schema)
        assertEquals(4000.0, m.jar.balance, 0.0)
        assertEquals(6000.0, m.jar.full, 0.0)
        assertTrue(m.accounts.isEmpty())
    }

    @Test fun newDataIsLeftAlone() {
        val d = AppData(schema = 2, jar = Jar(balance = 10.0, full = 100.0))
        assertEquals(d.jar, Repo.migrate(d).jar)
    }
}
