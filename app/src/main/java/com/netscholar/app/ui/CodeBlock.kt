@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val CODE_LANGS = listOf(
    "Python", "Java", "Kotlin", "JavaScript", "TypeScript", "C", "C++", "C#", "PHP", "SQL",
    "HTML", "CSS", "Bash", "Dart", "Go", "Rust", "Swift", "Other"
)

private val CODE_BG = Color(0xFF011627)
private val C_DEFAULT = Color(0xFFD6DEEB)
private val C_KEYWORD = Color(0xFFC792EA)
private val C_STRING = Color(0xFFC3E88D)
private val C_NUMBER = Color(0xFFF78C6C)
private val C_COMMENT = Color(0xFF637777)
private val C_FUNCTION = Color(0xFF82AAFF)
private val C_TYPE = Color(0xFFFFCB6B)
private val C_LINE_NO = Color(0xFF4B6479)

private const val JS = "break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof let new null return super switch this throw try typeof var void while with yield async await of true false undefined"
private const val CFAMILY = "auto break case char const continue default do double else enum extern float for goto if inline int long register return short signed sizeof static struct switch typedef union unsigned void volatile while NULL true false"

private val KEYWORDS: Map<String, Set<String>> = mapOf(
    "Python" to "and as assert break class continue def del elif else except finally for from global if import in is lambda None nonlocal not or pass raise return try while with yield True False self print",
    "Java" to "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new null package private protected public return short static super switch synchronized this throw throws transient try void volatile while true false var record",
    "Kotlin" to "as break class continue do else false for fun if in interface is null object package return super this throw true try typealias val var when while by catch constructor finally import init abstract companion const data enum final inline inner internal lateinit open operator out override private protected public sealed suspend vararg",
    "JavaScript" to JS,
    "TypeScript" to "$JS interface type enum implements namespace readonly private public protected abstract declare as any number string boolean",
    "C" to CFAMILY,
    "C++" to "$CFAMILY class public private protected namespace using template typename new delete this virtual override bool nullptr try catch throw cout cin endl std",
    "C#" to "abstract as base bool break byte case catch char class const continue decimal default delegate do double else enum event false finally float for foreach if in int interface internal is lock long namespace new null object operator out override private protected public readonly ref return sealed short static string struct switch this throw true try using var virtual void while",
    "PHP" to "abstract and array as break case catch class clone const continue default do echo else elseif empty extends false final finally for foreach function global if implements include interface isset namespace new null or print private protected public require return static switch this throw true try use var while",
    "SQL" to "select from where and or not insert into values update set delete create table drop alter add column primary key foreign references join inner left right outer on group by order having limit offset as distinct count sum avg min max null like in between is union all index view",
    "HTML" to "html head body div span p a img ul ol li table tr td th form input button script style link meta title h1 h2 h3 h4 h5 h6 br hr nav header footer section",
    "CSS" to "color background margin padding border display flex grid position width height font text align none auto important",
    "Bash" to "if then else elif fi for while do done case esac function in echo cd ls cat grep sudo export return exit",
    "Dart" to "abstract as assert async await break case catch class const continue default do dynamic else enum extends false final finally for if implements import in is late new null on required return static super switch this throw true try var void while with yield",
    "Go" to "break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var true false nil",
    "Rust" to "as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while",
    "Swift" to "as break case catch class continue default defer do else enum extension false for func guard if import in init let nil private public return self static struct super switch throw true try var while",
    "Other" to ""
).mapValues { it.value.split(" ").filter { w -> w.isNotEmpty() }.toSet() }

/** Small, fast syntax colouring: comments, strings, numbers, keywords, function names and types. */
fun highlight(code: String, lang: String): AnnotatedString {
    val kw = KEYWORDS[lang].orEmpty()
    val ci = lang == "SQL" || lang == "HTML" || lang == "CSS"
    val hash = lang == "Python" || lang == "Bash" || lang == "PHP"
    val slash = lang !in setOf("Python", "Bash", "SQL", "HTML", "CSS")
    val block = lang !in setOf("Python", "Bash", "SQL", "HTML")
    val n = code.length
    return buildAnnotatedString {
        fun put(s: String, c: Color, bold: Boolean = false) =
            withStyle(SpanStyle(color = c, fontWeight = if (bold) FontWeight.Bold else null)) { append(s) }
        var i = 0
        while (i < n) {
            val c = code[i]
            when {
                block && code.startsWith("/*", i) -> {
                    val e = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    put(code.substring(i, e), C_COMMENT); i = e
                }
                slash && code.startsWith("//", i) || hash && c == '#' || lang == "SQL" && code.startsWith("--", i) -> {
                    val e = code.indexOf('\n', i).let { if (it < 0) n else it }
                    put(code.substring(i, e), C_COMMENT); i = e
                }
                lang == "HTML" && code.startsWith("<!--", i) -> {
                    val e = code.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                    put(code.substring(i, e), C_COMMENT); i = e
                }
                c == '"' || c == '\'' || c == '`' -> {
                    var j = i + 1
                    while (j < n && code[j] != c && (code[j] != '\n' || c == '`')) { if (code[j] == '\\') j++; j++ }
                    val e = minOf(n, j + 1)
                    put(code.substring(i, e), C_STRING); i = e
                }
                lang == "HTML" && c == '<' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '/') -> {
                    val e = code.indexOf('>', i).let { if (it < 0) n else it + 1 }
                    put(code.substring(i, e), C_KEYWORD); i = e
                }
                c.isDigit() -> {
                    var j = i
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                    put(code.substring(i, j), C_NUMBER); i = j
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    var j = i
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '$')) j++
                    val w = code.substring(i, j)
                    var k = j
                    while (k < n && code[k] == ' ') k++
                    when {
                        (if (ci) w.lowercase() else w) in kw -> put(w, C_KEYWORD, bold = true)
                        k < n && code[k] == '(' -> put(w, C_FUNCTION)
                        w[0].isUpperCase() && w.length > 1 -> put(w, C_TYPE)
                        else -> put(w, C_DEFAULT)
                    }
                    i = j
                }
                else -> { put(c.toString(), C_DEFAULT); i++ }
            }
        }
    }
}

/** Dark code box with line numbers and coloured tokens. [maxLines] shortens it in the feed. */
@Composable
fun CodeBlock(code: String, lang: String, maxLines: Int? = null, modifier: Modifier = Modifier) {
    val all = code.lines()
    val truncated = maxLines != null && all.size > maxLines
    val shown = if (truncated) all.take(maxLines!!) else all
    val styled = remember(code, lang, maxLines) { highlight(shown.joinToString("\n"), lang) }
    val numbers = remember(shown.size) { (1..shown.size).joinToString("\n") }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CODE_BG)) {
        Column(Modifier.padding(12.dp)) {
            Text(lang, color = C_LINE_NO, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Text(numbers, color = C_LINE_NO, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.End)
                Spacer(Modifier.width(12.dp))
                Text(styled, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp, softWrap = false)
            }
            if (truncated) Text("… open the post to see all ${all.size} lines", color = C_LINE_NO, fontSize = 11.sp)
        }
    }
}

/** Code section of the question composer: pick a language, type code, see the coloured preview. */
@Composable
fun CodeBuilder(
    enabled: Boolean, onEnabled: (Boolean) -> Unit,
    lang: String, onLang: (String) -> Unit,
    code: String, onCode: (String) -> Unit
) {
    RoyalCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = enabled, onCheckedChange = onEnabled)
            Text("Add a code snippet", Modifier.weight(1f))
        }
        if (enabled) {
            Text("Language", fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CODE_LANGS.forEach { l -> FilterChip(selected = lang == l, onClick = { onLang(l) }, label = { Text(l) }) }
            }
            OutlinedTextField(
                code, { onCode(it.take(4000)) }, label = { Text("Type or paste your code") }, minLines = 6,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp), modifier = Modifier.fillMaxWidth()
            )
            Text("${code.length}/4000", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (code.isNotBlank()) {
                Text("Preview", fontWeight = FontWeight.SemiBold)
                CodeBlock(code, lang, maxLines = 12)
            }
        }
    }
}
