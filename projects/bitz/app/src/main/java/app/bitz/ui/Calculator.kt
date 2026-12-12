package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.LocalUi
import app.bitz.data.AppData
import app.bitz.data.Calc
import app.bitz.data.TxnType
import java.math.RoundingMode

/**
 * A basic calculator, from the + menu: add up a receipt, split a bill. It only calculates; the
 * result can then be recorded as an expense through the usual form (validated and saved there).
 */
@Composable
fun CalculatorSheet(data: AppData, keys: String = "") {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    // The typed keys are the state, so it survives rotation; [keys] pre-fills it for previews.
    var typed by rememberSaveable { mutableStateOf(keys) }
    val calc = remember(typed) { typed.fold(Calc()) { c, k -> c.key(k) } }
    // Like a phone calculator: the sum as you type it, big, and what it comes to under it.
    val big = if (calc.error == null && calc.expression.isNotEmpty()) calc.expression else calc.shown
    val size = when { big.length <= 9 -> 52.sp; big.length <= 12 -> 42.sp; big.length <= 16 -> 34.sp; else -> 28.sp }
    val preview = calc.preview?.let { "= " + Calc.grouped(Calc.plain(it)) }

    Text("Calculator", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), horizontalAlignment = Alignment.End) {
        Text(big, fontSize = size, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
            color = if (calc.error != null) extra.negative else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { contentDescription = big + (preview?.let { ", equals ${it.removePrefix("= ")}" } ?: "") })
        Text(preview ?: "", style = MaterialTheme.typography.titleLarge, color = extra.muted, maxLines = 1, modifier = Modifier.heightIn(min = 30.dp))
    }

    val keyH = if (LocalConfiguration.current.screenHeightDp < 700) 50.dp else 58.dp
    val rows = listOf("C÷×⌫", "789−", "456+", "123=", "0.")
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val isOp = k in "÷×−+"
                    val isEq = k == '='
                    // "0" is three keys wide on the last row and "." one; "=" sits above, at the right.
                    val w = if (row == "0." && k == '0') 3f else 1f
                    Box(
                        Modifier.weight(w).height(keyH).clip(RoundedCornerShape(18.dp))
                            .background(when {
                                isEq -> MaterialTheme.colorScheme.primary
                                isOp || k == 'C' -> extra.tint
                                else -> MaterialTheme.colorScheme.surfaceContainer
                            })
                            .semantics {
                                role = Role.Button
                                contentDescription = when (k) {
                                    '⌫' -> "Delete"; '.' -> "Point"; 'C' -> "Clear"; '÷' -> "Divide"; '×' -> "Times"
                                    '−' -> "Minus"; '+' -> "Plus"; '=' -> "Equals"; else -> k.toString()
                                }
                            }
                            .pressable(scaleTo = 0.94f, feedback = { it.tap() }) { typed = if (k == 'C') "" else typed + k },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (k == '⌫') Icon(Icons.AutoMirrored.Outlined.Backspace, null, Modifier.size(22.dp))
                        else Text(k.toString(), fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                            color = when { isEq -> Color.White; isOp || k == 'C' -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurface })
                    }
                }
            }
        }
    }

    // Use the answer: open the expense form with it filled in (to the centavo). Nothing is saved here.
    val pesos = calc.answer?.setScale(2, RoundingMode.HALF_UP)?.takeIf { it.signum() > 0 }
    Spacer(Modifier.height(16.dp))
    PrimaryButton(pesos?.let { "Record ${app.bitz.data.money(it.toDouble(), cur, false)} as an expense" } ?: "Record as an expense",
        Modifier.fillMaxWidth(), enabled = pesos != null) {
        feel.select(); ui.sheet(app.bitz.ui.Sheet.AddTxn(TxnType.OUT, amount = pesos!!.toDouble()))
    }
}
