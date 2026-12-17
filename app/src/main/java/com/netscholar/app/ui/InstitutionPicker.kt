@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Institutions

/**
 * Country, then institution. Start typing a country to pick it; its institutions are suggested.
 * If the school is not in the list, the student just types its name.
 */
@Composable
fun InstitutionPicker(
    country: String, onCountry: (String) -> Unit,
    institution: String, onInstitution: (String) -> Unit,
    onType: (String) -> Unit
) {
    val ctx = LocalContext.current
    var all by remember { mutableStateOf<List<Institutions.Entry>?>(null) }
    var loadError by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try { all = Institutions.load(ctx) } catch (e: Exception) { loadError = true; all = emptyList() }
    }
    val countries = remember(all) { all?.let { Institutions.countries(it) }.orEmpty() }
    val known = country in countries
    val ofCountry = remember(all, country) { if (known) Institutions.forCountry(all.orEmpty(), country) else emptyList() }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(country, { onCountry(it.take(60)) }, label = { Text("Country (start typing)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (country.isNotBlank() && !known) {
            countries.filter { it.contains(country.trim(), ignoreCase = true) }.take(5).forEach { c ->
                TextButton(onClick = { onCountry(c) }) { Text(c) }
            }
        }
        OutlinedTextField(
            institution, { onInstitution(it.take(120)) },
            label = { Text("Institution (pick one or type your own)") }, modifier = Modifier.fillMaxWidth()
        )
        val q = institution.trim()
        val suggestions = if (q.isBlank()) ofCountry.take(5) else ofCountry.filter { it.name.contains(q, true) && !it.name.equals(q, true) }.take(6)
        suggestions.forEach { e ->
            TextButton(onClick = { onInstitution(e.name); onType(Institutions.guessType(e.name)) }) { Text(e.name) }
        }
        when {
            all == null -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Loading the list of schools...", style = MaterialTheme.typography.bodySmall)
            }
            loadError -> Text("Could not load the list (no internet?). Type your institution's name instead.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            known && ofCountry.isEmpty() -> Text("No schools listed for this country yet. Type yours.", style = MaterialTheme.typography.bodySmall)
            else -> Text("Not in the list? Just type your institution's name. It will be added for you.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
