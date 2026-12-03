package app.lumen.launcher.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.launcher.R
import app.lumen.launcher.ui.theme.SlabColors
import app.lumen.launcher.ui.theme.SlabType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Zeigt die Lizenztexte, die mit der App ausgeliefert werden (assets/licenses). */
class LicensesActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val lines by produceState(emptyList<String>()) {
                value = withContext(Dispatchers.IO) {
                    FILES.flatMap { name ->
                        assets.open("licenses/$name").bufferedReader().use { it.readLines() } + listOf("", "----------", "")
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize().background(SlabColors.Night).safeDrawingPadding().padding(horizontal = 18.dp)) {
                item { BasicText(stringResource(R.string.licenses), style = SlabType.Headline.copy(color = SlabColors.Cream)) }
                item {
                    BasicText(
                        stringResource(R.string.weather_credit),
                        Modifier.padding(vertical = 12.dp),
                        style = SlabType.Body.copy(color = SlabColors.Lime),
                    )
                }
                items(lines) { BasicText(it, style = SlabType.Small.copy(color = SlabColors.Cream)) }
            }
        }
    }

    private companion object {
        val FILES = listOf("NOTICE", "THIRD_PARTY_LICENSES.md", "LICENSE")
    }
}
