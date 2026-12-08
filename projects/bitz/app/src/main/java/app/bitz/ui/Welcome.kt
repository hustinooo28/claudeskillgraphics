package app.bitz.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.bitz.R
import app.bitz.data.*

private data class Preset(val name: String, val kind: AccountKind, val source: String?, val defaultOn: Boolean)

private val presets = listOf(
    Preset("Cash", AccountKind.CASH, null, true),
    Preset("GCash", AccountKind.EWALLET, "gcash", true),
    Preset("GoTyme", AccountKind.BANK, "gotyme", true),
    Preset("ShopeePay", AccountKind.EWALLET, "shopee", false),
    Preset("SPayLater", AccountKind.CREDIT, "shopee", true),
    Preset("TikTok PayLater", AccountKind.CREDIT, "tiktok", false),
    Preset("Maya", AccountKind.EWALLET, "maya", false),
)

@Composable
fun Welcome() {
    val on = remember { mutableStateMapOf<String, Boolean>().apply { presets.forEach { put(it.name, it.defaultOn) } } }
    val bal = remember { mutableStateMapOf<String, String>() }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(88.dp))
            Spacer(Modifier.height(18.dp))
            Text("Bitz", style = MaterialTheme.typography.displayLarge)
            Text("Pay, save and manage your fundz — bit by bit.", style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            Text(
                "Track every peso across your wallets, get reminded before SPayLater and loan dues, " +
                    "and build a payoff plan that actually ends.",
                style = MaterialTheme.typography.bodyLarge, color = extra.muted, modifier = Modifier.padding(top = 12.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text("Where's your money?", style = MaterialTheme.typography.headlineSmall)
            Text("Pick what you use and enter today's balance. You can change this anytime.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            presets.forEach { p ->
                val checked = on[p.name] == true
                BCard(Modifier.padding(bottom = 8.dp), padding = 12.dp, onClick = { on[p.name] = !checked }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SourceBadge(p.source, fallback = p.name)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                            Text(if (p.kind == AccountKind.CREDIT) "Available credit" else p.kind.label, style = MaterialTheme.typography.bodySmall, color = extra.muted)
                        }
                        Checkbox(checked, { on[p.name] = it }, colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary))
                    }
                    if (checked) {
                        Spacer(Modifier.height(8.dp))
                        Field(bal[p.name] ?: "", { bal[p.name] = it }, if (p.kind == AccountKind.CREDIT) "Available credit" else "Balance today",
                            number = true, prefix = "₱")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Get started", Modifier.fillMaxWidth()) {
                val accounts = presets.filter { on[it.name] == true }.map {
                    Account(name = it.name, kind = it.kind, source = it.source, balance = (bal[it.name] ?: "").toAmount())
                }
                Repo.update { d -> d.copy(accounts = d.accounts + accounts, settings = d.settings.copy(onboarded = true)) }
            }
            Text("Everything stays on your phone. No sign-up, no ads.", style = MaterialTheme.typography.bodySmall,
                color = extra.muted, modifier = Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally))
        }
    }
}
