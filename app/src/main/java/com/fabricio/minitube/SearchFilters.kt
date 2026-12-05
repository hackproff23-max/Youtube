package com.fabricio.minitube

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class DateFilter(val label: String) {
    ANY("Qualquer data"),
    HOUR("Última hora"),
    TODAY("Hoje"),
    YESTERDAY("Ontem"),
    DAYS3("Últimos 3 dias"),
    WEEK("Última semana"),
    WEEKS2("2 semanas"),
    WEEKS3("3 semanas"),
    MONTH("Último mês"),
    MONTHS3("3 meses"),
    MONTHS6("6 meses"),
    YEAR("Último ano"),
    OLDER("Mais de 1 ano"),
    CUSTOM("Escolher datas")
}

enum class SortFilter(val label: String, val value: String) {
    RELEVANCE("Relevância", "relevance"),
    DATE("Mais recentes", "date"),
    VIEWS("Mais vistos", "viewCount"),
    RATING("Melhor avaliados", "rating"),
    TITLE("Título (A-Z)", "title")
}

enum class DurationFilter(val label: String, val value: String?) {
    ANY("Qualquer duração", null),
    SHORT("Menos de 4 min", "short"),
    MEDIUM("4 a 20 min", "medium"),
    LONG("Mais de 20 min", "long")
}

enum class LiveFilter(val label: String, val value: String?) {
    ANY("Todos", null),
    LIVE("Ao vivo agora", "live"),
    UPCOMING("Em breve", "upcoming"),
    COMPLETED("Lives encerradas", "completed")
}

enum class CategoryFilter(val label: String, val value: String?) {
    ANY("Todas", null),
    MUSIC("Música", "10"),
    GAMES("Jogos", "20"),
    SPORTS("Esportes", "17"),
    TECH("Ciência e tecnologia", "28"),
    NEWS("Notícias", "25"),
    COMEDY("Comédia", "23"),
    ENTERTAINMENT("Entretenimento", "24"),
    EDUCATION("Educação", "27"),
    FILM("Filmes e animação", "1"),
    CARS("Carros", "2"),
    ANIMALS("Animais", "15"),
    PEOPLE("Pessoas e blogs", "22"),
    HOWTO("Dicas e estilo", "26")
}

enum class RegionFilter(val label: String, val region: String?, val language: String?) {
    BR("Brasil", "BR", "pt"),
    PT("Portugal", "PT", "pt"),
    US("Estados Unidos", "US", "en"),
    ES("Espanha", "ES", "es"),
    JP("Japão", "JP", "ja"),
    WORLD("Sem preferência", null, null)
}

enum class SafeFilter(val label: String, val value: String) {
    MODERATE("Moderado", "moderate"),
    STRICT("Restrito", "strict")
}

data class SearchFilters(
    val date: DateFilter = DateFilter.ANY,
    val from: Long? = null, // datas do calendário (meia-noite UTC)
    val to: Long? = null,
    val sort: SortFilter = SortFilter.RELEVANCE,
    val duration: DurationFilter = DurationFilter.ANY,
    val live: LiveFilter = LiveFilter.ANY,
    val category: CategoryFilter = CategoryFilter.ANY,
    val region: RegionFilter = RegionFilter.BR,
    val safe: SafeFilter = SafeFilter.MODERATE,
    val hd: Boolean = false,
    val captions: Boolean = false,
    val creativeCommons: Boolean = false
) {
    val activeCount: Int
        get() = listOf(
            date != DateFilter.ANY, sort != SortFilter.RELEVANCE, duration != DurationFilter.ANY,
            live != LiveFilter.ANY, category != CategoryFilter.ANY, region != RegionFilter.BR,
            safe != SafeFilter.MODERATE, hd, captions, creativeCommons
        ).count { it }

    val dateLabel: String
        get() = if (date == DateFilter.CUSTOM && from != null) {
            val f = SimpleDateFormat("dd/MM/yy", Locale("pt", "BR"))
            f.timeZone = TimeZone.getTimeZone("UTC")
            "${f.format(Date(from))} a ${f.format(Date(to ?: from))}"
        } else date.label

    // Parâmetros enviados para search.list
    fun params(): List<Pair<String, String>> {
        val list = mutableListOf("order" to sort.value, "safeSearch" to safe.value)
        val (after, before) = dateRange()
        after?.let { list.add("publishedAfter" to rfc3339(it)) }
        before?.let { list.add("publishedBefore" to rfc3339(it)) }
        duration.value?.let { list.add("videoDuration" to it) }
        live.value?.let { list.add("eventType" to it) }
        category.value?.let { list.add("videoCategoryId" to it) }
        region.region?.let { list.add("regionCode" to it) }
        region.language?.let { list.add("relevanceLanguage" to it) }
        if (hd) list.add("videoDefinition" to "high")
        if (captions) list.add("videoCaption" to "closedCaption")
        if (creativeCommons) list.add("videoLicense" to "creativeCommon")
        return list
    }

    private fun dateRange(): Pair<Long?, Long?> {
        // Arredonda para o minuto
        val now = System.currentTimeMillis() / 60_000 * 60_000
        val hour = 3_600_000L
        val day = 24 * hour
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return when (date) {
            DateFilter.ANY -> null to null
            DateFilter.HOUR -> now - hour to null
            DateFilter.TODAY -> midnight to null
            DateFilter.YESTERDAY -> midnight - day to midnight
            DateFilter.DAYS3 -> now - 3 * day to null
            DateFilter.WEEK -> now - 7 * day to null
            DateFilter.WEEKS2 -> now - 14 * day to null
            DateFilter.WEEKS3 -> now - 21 * day to null
            DateFilter.MONTH -> now - 30 * day to null
            DateFilter.MONTHS3 -> now - 90 * day to null
            DateFilter.MONTHS6 -> now - 180 * day to null
            DateFilter.YEAR -> now - 365 * day to null
            DateFilter.OLDER -> null to now - 365 * day
            DateFilter.CUSTOM -> from?.let { localDay(it, 0) } to (to ?: from)?.let { localDay(it, 1) }
        }
    }

    // Converte o dia escolhido no calendário (UTC) para a meia-noite no horário do celular
    private fun localDay(utc: Long, addDays: Int): Long {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
        return Calendar.getInstance().apply {
            clear()
            set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
            add(Calendar.DAY_OF_MONTH, addDays)
        }.timeInMillis
    }

    private fun rfc3339(time: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(time))
    }
}

data class SearchRequest(val id: Int = 0, val query: String = "", val filters: SearchFilters = SearchFilters())

// Atalhos de data logo abaixo da barra de pesquisa
@Composable
fun QuickFilterBar(filters: SearchFilters, onOpen: () -> Unit, onChange: (SearchFilters) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AssistChip(
            onClick = onOpen, label = { Text("Filtros") },
            leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) }
        )
        if (filters.date == DateFilter.CUSTOM) {
            FilterChip(selected = true, onClick = onOpen, label = { Text(filters.dateLabel) })
        }
        listOf(DateFilter.ANY, DateFilter.TODAY, DateFilter.DAYS3, DateFilter.WEEK, DateFilter.WEEKS3, DateFilter.MONTH, DateFilter.YEAR)
            .forEach { d ->
                FilterChip(
                    selected = filters.date == d,
                    onClick = { onChange(filters.copy(date = d, from = null, to = null)) },
                    label = { Text(d.label) }
                )
            }
        FilterChip(
            selected = filters.live == LiveFilter.LIVE,
            onClick = { onChange(filters.copy(live = if (filters.live == LiveFilter.LIVE) LiveFilter.ANY else LiveFilter.LIVE)) },
            label = { Text("Ao vivo") }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(current: SearchFilters, onDismiss: () -> Unit, onApply: (SearchFilters) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    var calendar by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.9f)) {
            Text("Filtros de pesquisa", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Section("Data de envio", DateFilter.values().toList(), draft.date,
                    { if (it == DateFilter.CUSTOM && draft.date == it) draft.dateLabel else it.label }) {
                    if (it == DateFilter.CUSTOM) calendar = true
                    else draft = draft.copy(date = it, from = null, to = null)
                }
                Section("Ordenar por", SortFilter.values().toList(), draft.sort, { it.label }) { draft = draft.copy(sort = it) }
                Section("Duração", DurationFilter.values().toList(), draft.duration, { it.label }) { draft = draft.copy(duration = it) }
                Section("Transmissão ao vivo", LiveFilter.values().toList(), draft.live, { it.label }) { draft = draft.copy(live = it) }
                Section("Categoria", CategoryFilter.values().toList(), draft.category, { it.label }) { draft = draft.copy(category = it) }
                Title("Recursos")
                Toggle("Somente HD", draft.hd) { draft = draft.copy(hd = it) }
                Toggle("Com legendas", draft.captions) { draft = draft.copy(captions = it) }
                Toggle("Licença Creative Commons", draft.creativeCommons) { draft = draft.copy(creativeCommons = it) }
                Section("Região e idioma preferidos", RegionFilter.values().toList(), draft.region, { it.label }) { draft = draft.copy(region = it) }
                Section("Conteúdo seguro", SafeFilter.values().toList(), draft.safe, { it.label }) { draft = draft.copy(safe = it) }
                Spacer(Modifier.height(12.dp))
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { draft = SearchFilters() }, modifier = Modifier.weight(1f)) { Text("Limpar") }
                Button(onClick = { onApply(draft) }, modifier = Modifier.weight(1f)) { Text("Aplicar") }
            }
        }
    }

    if (calendar) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = draft.from,
            initialSelectedEndDateMillis = draft.to
        )
        Dialog(onDismissRequest = { calendar = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { calendar = false }) { Text("Cancelar") }
                        TextButton(
                            enabled = state.selectedStartDateMillis != null,
                            onClick = {
                                draft = draft.copy(
                                    date = DateFilter.CUSTOM,
                                    from = state.selectedStartDateMillis,
                                    to = state.selectedEndDateMillis ?: state.selectedStartDateMillis
                                )
                                calendar = false
                            }
                        ) { Text("Confirmar") }
                    }
                    DateRangePicker(state = state, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Section(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Title(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onPick(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun LoadMore(loading: Boolean, error: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        if (loading) CircularProgressIndicator()
        else OutlinedButton(onClick = onClick) { Text("Carregar mais") }
    }
}
