package app.bitz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*

/** "Safe to spend ₱3,240 · about ₱460 a day until payday (Dec 15)". Under the balance on Home; tap for the breakdown. */
@Composable
fun SafeLine(data: AppData, modifier: Modifier = Modifier, start: Boolean = false) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val s = remember(data) { data.safeToSpend() }
    Column(
        modifier.pressable(scaleTo = 0.97f) { ui.sheet(Sheet.SafeToSpend) }.padding(horizontal = if (start) 0.dp else 12.dp, vertical = 4.dp),
        horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (s.short > 0) Text("${money(s.short, cur, false)} short for what's due", style = MaterialTheme.typography.titleSmall, color = extra.negative)
            else {
                Text("Can still spend ", style = MaterialTheme.typography.titleSmall, color = extra.muted)
                Text(money(s.safe, cur, false), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Icon(Icons.Outlined.ChevronRight, "View breakdown", Modifier.size(18.dp), tint = extra.muted)
        }
        Text(
            if (s.short > 0) s.untilText.replaceFirstChar { it.uppercase() } + " · tap to see what's due"
            else "About ${money(s.perDay, cur, false)} a day ${s.untilText}",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, textAlign = if (start) TextAlign.Start else TextAlign.Center,
        )
        if (s.stale && data.txns.isNotEmpty()) Text(
            if (s.gap == null) "No spending recorded yet, so this may be high" else "Not updated for ${s.gap} days, so this may be high",
            style = MaterialTheme.typography.bodySmall, color = extra.warn, textAlign = if (start) TextAlign.Start else TextAlign.Center,
        )
    }
}

/** The breakdown: jar, what's held back and why, and what's left. Estimates are labeled as such. */
@Composable
fun SafeToSpendSheet(data: AppData) {
    val ui = LocalUi.current
    val close = LocalClose.current
    val cur = data.settings.currency
    val s = remember(data) { data.safeToSpend() }
    val m = { v: Double -> money(v, cur, false) }

    FormTitle("Money you can still spend", s.untilText.replaceFirstChar { it.uppercase() })
    if (s.short > 0) {
        Text("${m(s.short)} short", style = MaterialTheme.typography.displaySmall, color = extra.negative)
        Text("Your jar doesn't cover what's due before your next income. Add money you have outside the jar, or pay the most urgent first.",
            style = MaterialTheme.typography.bodyMedium, color = extra.muted)
    } else {
        MoneyText(s.safe, cur, MaterialTheme.typography.displaySmall, MaterialTheme.colorScheme.primary, decimals = false)
        Text("About ${m(s.perDay)} a day for ${s.days} day${if (s.days == 1) "" else "s"}" +
            (if (s.spentToday > 0) " · ${m(s.spentToday)} spent today" else ""),
            style = MaterialTheme.typography.bodyMedium, color = extra.muted)
    }

    if (s.stale) {
        Spacer(Modifier.height(12.dp))
        BCard(color = extra.tint, padding = 14.dp) {
            Text(
                if (s.gap == null) "You haven't recorded any spending yet, so Bitz can't tell what's already gone. Your real safe-to-spend may be lower."
                else "Your recorded spending today is ${m(s.spentToday)}, but you haven't updated your expenses for ${s.gap} days. Your actual available spending money may be lower.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            Text("Add what you spent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.pressable { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }.padding(vertical = 4.dp))
        }
    }

    Spacer(Modifier.height(16.dp))
    ListCard {
        Line("In your jar", m(s.jar), bold = true)
        Hairline()
        Line("Reserved for payments", "− " + m(s.reservedPayments))
        s.payments.forEach { r ->
            Sub(r.name + " · " + (if (r.late) "late since ${r.day!!.pretty()}" else "due ${r.day!!.pretty()}"), m(r.amount), if (r.late) extra.negative else null)
        }
        if (s.payments.isEmpty()) Sub("Nothing due before then", "")
        Hairline()
        Line("Set aside for essentials", "− " + m(s.reservedEssentials))
        s.essentials.forEach { r -> Sub("${r.name} budget, what's left until then", m(r.amount)) }
        if (s.essentials.isEmpty()) Sub("Add a food or fare budget to keep it aside here", "", action = { ui.sheet(Sheet.EditBudget()) })
        if (s.commitments.isNotEmpty()) {
            Hairline()
            Line("Goals and set-asides this week", "− " + m(s.reservedCommitments))
            s.commitments.forEach { r -> Sub(r.name, m(r.amount)) }
        }
        Hairline()
        Line(if (s.short > 0) "Short" else "You can still spend", if (s.short > 0) "− " + m(s.short) else m(s.safe), bold = true,
            color = if (s.short > 0) extra.negative else MaterialTheme.colorScheme.primary)
    }

    Spacer(Modifier.height(12.dp))
    val notes = buildList {
        if (s.inJars > 0) add("${m(s.inJars)} already in your goal and set-aside jars isn't counted here: it has left your jar.")
        if (s.noIncome) add("No income is set, so this covers the next 7 days.")
        else if (s.incomeEstimated) add("Your next income date is an estimate from your pay schedule.")
        add("Money you're expecting isn't counted until it's in your jar.")
    }
    notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp)) }
    if (s.noIncome) {
        Spacer(Modifier.height(10.dp))
        SoftButton("Add your income", androidx.compose.material.icons.Icons.Outlined.ChevronRight, Modifier.fillMaxWidth()) { ui.sheet(Sheet.EditProfile) }
    }
    FormActions("Done", true, onSave = {}, onDone = close)
}

@Composable
private fun Line(label: String, value: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = if (bold) FontWeight.SemiBold else null, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = if (bold) FontWeight.SemiBold else null)
    }
}

@Composable
private fun Sub(label: String, value: String, color: Color? = null, action: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (action != null) Modifier.pressable(onClick = action) else Modifier).padding(start = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = color ?: if (action != null) MaterialTheme.colorScheme.primary else extra.muted,
            modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = color ?: extra.muted)
    }
}
