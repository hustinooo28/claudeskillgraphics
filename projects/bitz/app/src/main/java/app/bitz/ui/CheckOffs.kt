package app.bitz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*

/**
 * "Did you do these?" on Home. One tap on the check moves the money: the goal gets it, or the
 * loan/bill is marked paid, and it comes out of the jar. A checked row stays put with Undo,
 * so a slip is one tap to fix. Tapping the words opens the full form to change the amount.
 */
@Composable
fun CheckOffCard(data: AppData, modifier: Modifier = Modifier, preview: Map<String, Double> = emptyMap()) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val live = remember(data) { data.checkOffs() }
    // Rows checked while this screen is open: key → (question, undo, amount moved).
    val checked = remember { mutableStateMapOf<String, Pair<CheckOff, CheckUndo?>>() }
    val order = remember { mutableStateListOf<String>() }
    val byKey = live.associateBy { it.key } + checked.mapValues { it.value.first }
    SideEffect { live.forEach { if (it.key !in order) order.add(it.key) } }
    val keys = (order.filter { it in byKey } + live.map { it.key }.filter { it !in order }).distinct()
    if (keys.isEmpty()) return
    var more by remember { mutableStateOf(false) }
    val shown = if (more) keys else keys.take(4)
    val left = keys.count { it !in checked && it !in preview }

    Column(modifier.animateContentSize()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (left == 0) "All done for now" else "Did you do these?", style = MaterialTheme.typography.titleLarge)
                Text("Tap ✓ and Bitz moves the money from your jar.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }
        ListCard {
            shown.forEachIndexed { i, k ->
                val c = byKey.getValue(k)
                val done = checked[k] != null || k in preview
                if (i > 0) Hairline(56.dp)
                CheckRow(c, cur, done,
                    onCheck = {
                        if (done) {
                            checked.remove(k)?.second?.let { Repo.undoCheckOff(it) }
                            feel.select()
                        } else if (data.jar.balance + 0.005 < c.amount) {
                            feel.error()
                            ui.toast("Your jar has ${money(data.jar.balance, cur, false)}. Change the amount here.")
                            open(ui, c)
                        } else {
                            checked[k] = c to Repo.checkOff(c)
                            if (c.kind == CheckOff.Kind.GOAL) feel.coin() else feel.success()
                        }
                    },
                    onOpen = { if (!done) open(ui, c) })
            }
            if (keys.size > 4) {
                Hairline(56.dp)
                Text(if (more) "Show less" else "Show ${keys.size - 4} more", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().pressable(scaleTo = 0.97f) { more = !more }.padding(vertical = 14.dp, horizontal = 56.dp))
            }
        }
    }
}

private fun open(ui: app.bitz.Ui, c: CheckOff) = when (c.kind) {
    CheckOff.Kind.GOAL -> ui.sheet(Sheet.Contribute(c.refId, amount = c.amount))
    CheckOff.Kind.LOAN -> ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, c.refId, c.name, "", c.amount, c.day ?: today(), installmentIndex = c.index)))
    CheckOff.Kind.BILL -> ui.sheet(Sheet.Pay(DueItem(DueKind.BILL, c.refId, c.name, "", c.amount, c.day ?: today())))
}

@Composable
private fun CheckRow(c: CheckOff, cur: String, done: Boolean, onCheck: () -> Unit, onOpen: () -> Unit) {
    val icon = when (c.kind) {
        CheckOff.Kind.GOAL -> Icons.Outlined.Savings
        CheckOff.Kind.LOAN -> Icons.Outlined.CreditCard
        CheckOff.Kind.BILL -> Icons.Outlined.ReceiptLong
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
            Icon(icon, null, modifier = Modifier.size(20.dp), tint = if (c.late && !done) extra.negative else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).pressable(scaleTo = 0.98f, onClick = onOpen)) {
            Text(
                if (!done) c.question else when (c.kind) {
                    CheckOff.Kind.GOAL -> "Saved to ${c.name}"
                    else -> "Paid ${c.name}"
                },
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (done) extra.muted else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                if (!done) c.sub else "From your jar · tap ✓ to undo",
                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (c.late && !done) extra.negative else extra.muted,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(money(c.amount, cur, false), style = MaterialTheme.typography.titleSmall,
            color = if (done) extra.muted else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(10.dp))
        val fill by animateColorAsState(if (done) MaterialTheme.colorScheme.primary else Color.Transparent, label = "check")
        Box(
            Modifier.size(40.dp).pressable(scaleTo = 0.85f, onClick = onCheck).clip(CircleShape).background(fill)
                .border(2.dp, if (done) MaterialTheme.colorScheme.primary else extra.hairline, CircleShape)
                .semantics {
                    role = Role.Checkbox
                    stateDescription = if (done) "Done" else "Not done"
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Check, if (done) "Undo ${c.name}" else "Yes, done: ${c.name}",
                tint = if (done) Color.White else extra.muted, modifier = Modifier.size(20.dp))
        }
    }
}
