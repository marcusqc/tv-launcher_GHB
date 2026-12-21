package nl.ndat.tvlauncher.ui.toolbar

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.ndat.tvlauncher.R
import nl.ndat.tvlauncher.data.resume.DestinationKind
import nl.ndat.tvlauncher.data.resume.LastDestinationStore
import nl.ndat.tvlauncher.data.search.SearchRepository
import nl.ndat.tvlauncher.data.search.SearchResults
import nl.ndat.tvlauncher.data.search.TitleResult
import nl.ndat.tvlauncher.data.search.WatchOption
import nl.ndat.tvlauncher.util.launchSafely
import org.koin.compose.koinInject

@Composable
fun ToolbarSearchButton() = Box {
	var open by remember { mutableStateOf(false) }

	IconButton(onClick = { open = true }) {
		Icon(
			imageVector = Icons.Outlined.Search,
			contentDescription = stringResource(R.string.search),
		)
	}

	if (open) SearchDialog(onDismiss = { open = false })
}

@Composable
private fun SearchDialog(onDismiss: () -> Unit) = Dialog(
	onDismissRequest = onDismiss,
	properties = DialogProperties(usePlatformDefaultWidth = false),
) {
	val context = LocalContext.current
	val repository = koinInject<SearchRepository>()
	val scope = rememberCoroutineScope()
	val firstResultFocus = remember { FocusRequester() }
	val listState = rememberLazyListState()

	var query by remember { mutableStateOf("") }
	var results by remember { mutableStateOf<SearchResults?>(null) }
	var loading by remember { mutableStateOf(false) }
	// Ignores answers to an older query that arrive late
	var generation by remember { mutableIntStateOf(0) }

	fun runSearch(text: String) {
		val trimmed = text.trim()
		if (trimmed.length < MIN_QUERY) return
		if (results?.query == trimmed && !loading) return
		val current = ++generation
		loading = true
		scope.launch {
			val found = repository.search(trimmed)
			if (current == generation) {
				results = found
				loading = false
			}
		}
	}

	fun open(option: WatchOption) {
		context.launchSafely(option.intent, DestinationKind.APP, option.appName)
		// To come back after the TV sleeps, the app itself is enough, not the search
		if (option.searches) {
			val launch = context.packageManager.getLeanbackLaunchIntentForPackage(option.packageName)
				?: context.packageManager.getLaunchIntentForPackage(option.packageName)
			if (launch != null) LastDestinationStore.record(context, DestinationKind.APP, launch, option.appName)
		}
		onDismiss()
	}

	// Set when the keyboard's action key is pressed: the results take the focus once they arrive
	var focusResults by remember { mutableStateOf(false) }

	fun submit() {
		runSearch(query)
		focusResults = true
	}

	// New results start at the top
	LaunchedEffect(results) {
		runCatching { listState.scrollToItem(0) }
		if (focusResults && results != null) {
			focusResults = false
			runCatching { firstResultFocus.requestFocus() }
		}
	}

	// Searches by itself once typing pauses
	LaunchedEffect(query) {
		delay(DEBOUNCE_MS)
		runSearch(query)
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.background(Color(0xFF121114))
			.padding(horizontal = 48.dp, vertical = 32.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Icon(Icons.Outlined.Search, contentDescription = null, tint = Color.White)
			// A plain Android field: the Fire TV keyboard handles it like in any app (Back closes the
			// keyboard and keeps the focus on the field, the field opens the keyboard only when clicked)
			val hint = stringResource(R.string.search_hint)
			AndroidView(
				factory = { viewContext ->
					EditText(viewContext).apply {
						setSingleLine()
						imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
						inputType = InputType.TYPE_CLASS_TEXT
						textSize = 24f
						setTextColor(android.graphics.Color.WHITE)
						setHintTextColor(0x99FFFFFF.toInt())
						this.hint = hint
						background = null
						setPadding(0, 0, 0, 0)
						doAfterTextChanged { query = it?.toString().orEmpty() }
						// Down goes to the first result (the first press after the keyboard closes was lost otherwise)
						setOnKeyListener { _, keyCode, event ->
							keyCode == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN &&
								runCatching { firstResultFocus.requestFocus() }.getOrDefault(false)
						}
						// The Fire TV keyboard shows "Next" whatever is asked: every action key searches
						setOnEditorActionListener { view, _, _ ->
							viewContext.getSystemService(InputMethodManager::class.java)
								.hideSoftInputFromWindow(view.windowToken, 0)
							submit()
							true
						}
						// Opens the keyboard right away, like the Amazon search
						// (once the dialog window has the focus, or the keyboard ignores the request)
						postDelayed({
							requestFocus()
							viewContext.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
						}, KEYBOARD_DELAY_MS)
					}
				},
				modifier = Modifier
					.width(640.dp)
					.focusProperties { down = firstResultFocus }
					.border(2.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp))
					.padding(horizontal = 16.dp, vertical = 10.dp),
			)
		}

		val current = results
		val status = when {
			loading -> stringResource(R.string.search_loading)
			current == null -> null
			current.failed -> stringResource(R.string.search_failed)
			current.titles.isEmpty() && current.channels.isEmpty() -> stringResource(R.string.search_none)
			else -> null
		}
		if (status != null) Text(status, color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodyLarge)

		// The first button of the list, wherever it is
		val firstTitle = current?.titles?.firstOrNull { it.options.isNotEmpty() }?.id
		val firstIsChannel = firstTitle == null && current?.channels?.isNotEmpty() == true
		val firstIsApp = firstTitle == null && !firstIsChannel
		fun Modifier.firstIf(condition: Boolean) = if (condition) focusRequester(firstResultFocus) else this

		if (current != null) LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) {
			if (current.titles.isNotEmpty()) item { SectionHeader(stringResource(R.string.search_titles)) }
			items(current.titles, key = { it.id }) { title -> TitleRow(title, first = title.id == firstTitle, firstFocus = firstResultFocus, onOpen = ::open) }

			if (current.channels.isNotEmpty()) {
				item { SectionHeader(stringResource(R.string.search_channels)) }
				item {
					LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						items(current.channels, key = { it.id }) { channel ->
							Button(modifier = Modifier.firstIf(firstIsChannel && channel == current.channels.first()), onClick = {
								context.launchSafely(channel.intent, DestinationKind.PROGRAM, channel.title)
								onDismiss()
							}) { Text(channel.title, maxLines = 1) }
						}
					}
				}
			}

			if (current.searchInApps.isNotEmpty()) {
				item { SectionHeader(stringResource(R.string.search_in_apps, current.query)) }
				item {
					LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						items(current.searchInApps, key = { it.packageName }) { option ->
							Button(
								modifier = Modifier.firstIf(firstIsApp && option == current.searchInApps.first()),
								onClick = { open(option) },
							) { Text(option.appName, maxLines = 1) }
						}
					}
				}
			}
		}
	}
}

@Composable
private fun SectionHeader(text: String) = Text(
	text = text,
	style = MaterialTheme.typography.titleMedium,
	color = Color(0xFFB8B8C0),
	modifier = Modifier.padding(top = 8.dp),
)

@Composable
private fun TitleRow(title: TitleResult, first: Boolean, firstFocus: FocusRequester, onOpen: (WatchOption) -> Unit) = Row(
	modifier = Modifier.fillMaxWidth(),
	horizontalArrangement = Arrangement.spacedBy(16.dp),
	verticalAlignment = Alignment.CenterVertically,
) {
	Box(
		modifier = Modifier
			.size(width = 60.dp, height = 90.dp)
			.clip(RoundedCornerShape(6.dp))
			.background(Color(0xFF2A2930)),
	) {
		if (title.imageUrl != null) AsyncImage(
			model = title.imageUrl,
			contentDescription = null,
			contentScale = ContentScale.Crop,
			modifier = Modifier.fillMaxSize(),
		)
	}
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Text(title.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
		Text(title.subtitle, color = Color(0xAAFFFFFF), style = MaterialTheme.typography.bodyMedium)
		if (title.options.isEmpty()) {
			Text(stringResource(R.string.search_not_in_apps), color = Color(0x77FFFFFF), style = MaterialTheme.typography.bodySmall)
		} else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			title.options.forEachIndexed { index, option ->
				val focus = if (first && index == 0) Modifier.focusRequester(firstFocus) else Modifier
				Button(onClick = { onOpen(option) }, modifier = focus.height(40.dp)) {
					Text(option.appName, maxLines = 1)
				}
			}
		}
	}
}

private const val MIN_QUERY = 2
private const val DEBOUNCE_MS = 900L
private const val KEYBOARD_DELAY_MS = 400L
