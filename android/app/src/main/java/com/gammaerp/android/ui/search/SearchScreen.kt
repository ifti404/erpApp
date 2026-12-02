package com.gammaerp.android.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.gammaerp.android.data.SearchHit
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.ui.LocalAppChrome

data class SearchUiState(
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val busy: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val store: LocalStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var job: Job? = null

    fun onQuery(value: String) {
        _state.update { it.copy(query = value) }
        job?.cancel()
        if (value.trim().length < 2) {
            _state.update { it.copy(hits = emptyList(), busy = false) }
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            delay(220)
            val hits = runCatching { store.search(value) }.getOrDefault(emptyList())
            _state.update { it.copy(hits = hits, busy = false) }
        }
    }

    fun clear() {
        job?.cancel()
        _state.value = SearchUiState()
    }
}

/** Header icon: a plain button now, the field lives on the search page. */
@Composable
fun SearchActionButton() {
    val chrome = LocalAppChrome.current
    IconButton(onClick = chrome.onOpenSearch) {
        Icon(Icons.Filled.Search, contentDescription = "Search")
    }
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val chrome = LocalAppChrome.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    // A real page means the keyboard stays up while typing.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQuery,
                placeholder = { Text("Search orders, customers, products") },
                singleLine = true,
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clear(); focus.requestFocus() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }

        if (state.busy) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                Text("Searching…", style = MaterialTheme.typography.bodySmall)
            }
        }

        when {
            state.query.trim().length < 2 -> CentralHint("Type at least 2 characters to search.")
            state.hits.isEmpty() && !state.busy -> CentralHint("Nothing found for \"${state.query}\".")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val groups = listOf(
                    "order" to "Orders",
                    "customer" to "Customers",
                    "supplier" to "Suppliers",
                    "product" to "Products",
                )
                groups.forEach { (kind, label) ->
                    val rows = state.hits.filter { it.kind == kind }
                    if (rows.isNotEmpty()) {
                        item(key = "header-$kind") {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                            )
                        }
                        items(rows.size, key = { "$kind-${rows[it].id}" }) { index ->
                            val hit = rows[index]
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        when (hit.kind) {
                                            "customer" -> hit.customerId?.let(chrome.onOpenCustomer)
                                            "supplier" -> hit.supplierId?.let(chrome.onOpenSupplier)
                                            "product" -> chrome.onOpenProducts()
                                            else -> chrome.onOpenSalesSearch(hit.title.substringBefore(" ·").trim())
                                        }
                                        onBack()
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        hit.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (hit.subtitle.isNotBlank()) {
                                        Text(
                                            hit.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CentralHint(text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
