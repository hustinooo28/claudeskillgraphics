package app.bitz.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.R
import app.bitz.assistant.Bitzy
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class TourPage(@DrawableRes val image: Int, val title: String, val body: String, val mood: Bitzy.Mood)

private val pages = listOf(
    TourPage(R.drawable.tour_jar, "Your jar is your money",
        "Add funds when money comes in, take out when you spend. Safe to spend shows what's really yours today.", Bitzy.Mood.HAPPY),
    TourPage(R.drawable.tour_checkoffs, "Did you do these?",
        "Bitz lists what's due and what to save. Tick one and the money leaves your jar. Nothing to type.", Bitzy.Mood.IDLE),
    TourPage(R.drawable.tour_safe, "Never guess what's safe",
        "Bills, loans and essentials are kept aside first. Money you're still waiting for isn't counted.", Bitzy.Mood.THINKING),
    TourPage(R.drawable.tour_plan, "Loans that fit your income",
        "Earn daily? Your plan is per day. Paid on the 15th and 30th? Per payday. Use your jar now, or just your income.", Bitzy.Mood.HAPPY),
    TourPage(R.drawable.tour_bitzy, "Meet Bitzy",
        "Ask in English or Taglish: \"magkano pwede ko gastusin?\" Bitzy works it out on your phone. Nothing is sent anywhere.", Bitzy.Mood.CELEBRATE),
)

/** A short swipeable tour shown the first time Bitz opens (and from Settings). Skip anytime. */
@Composable
fun Tutorial(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BitzyCharacter(pages[pager.currentPage].mood, 48.dp)
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = onDone) { Text("Skip") }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val p = pages[i]
            // Pages lean and shrink a little as they slide away.
            val off = ((pager.currentPage - i) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp).graphicsLayer { alpha = 1f - off * 0.5f; scaleX = 1f - off * 0.08f; scaleY = 1f - off * 0.08f },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Image(
                        painterResource(p.image), null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxHeight().aspectRatio(540f / 864f)
                            .shadow(18.dp, RoundedCornerShape(28.dp))
                            .clip(RoundedCornerShape(28.dp))
                            .border(6.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f), RoundedCornerShape(28.dp)),
                    )
                }
                Text(p.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(p.body, style = MaterialTheme.typography.bodyMedium, color = extra.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp).heightIn(min = 60.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i ->
                val on = i == pager.currentPage
                val w by animateDpAsState(if (on) 22.dp else 8.dp, label = "dot")
                val c by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else extra.hairline, label = "dotc")
                Box(Modifier.padding(horizontal = 3.dp).size(w, 8.dp).clip(CircleShape).background(c))
            }
        }
        PrimaryButton(if (last) "Get started" else "Next", Modifier.fillMaxWidth().padding(20.dp)) {
            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}
