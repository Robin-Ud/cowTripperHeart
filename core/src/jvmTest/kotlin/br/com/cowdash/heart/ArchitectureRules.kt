package br.com.cowdash.heart

/**
 * Regras de arquitetura do núcleo, conferidas sobre o texto dos fontes de `commonMain` (sem biblioteca extra).
 * Recebe `caminho relativo → conteúdo` para poder ser testada com amostras ruins.
 */
object ArchitectureRules {
    private const val ROOT = "br.com.cowdash.heart"
    private val blockComment = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
    private val lineComment = Regex("//[^\n]*")
    private val imports = Regex("^import\\s+([\\w.]+)", RegexOption.MULTILINE)
    private val objectDecl =
        Regex("^\\s*(?:(?:public|internal|private)\\s+)?(?:companion\\s+)?object\\b", RegexOption.MULTILINE)
    private val varDecl = Regex("^(?:(?:private|internal|public|protected|lateinit|@Volatile)\\s+)*var\\s+\\w+")
    private val topLevelVar = Regex("^(?:(?:public|internal|private)\\s+)?var\\s", RegexOption.MULTILINE)
    private val forbiddenTime =
        listOf(
            "currentTimeMillis",
            "nanoTime",
            "Clock.System",
            "TimeSource.Monotonic",
            "kotlin.random",
            "Random.",
            "Random(",
        )
    private val forbiddenInPublic = Regex("\\b(sealed|suspend|Flow<|UInt|ULong|UShort|UByte)\\b|Flow<")

    private fun strip(source: String): String = source.replace(blockComment, "").replace(lineComment, "")

    private fun domainOf(path: String): String = path.substringBefore('/', missingDelimiterValue = "")

    /** True se algum `object` (ou `companion object`) declara `var` como propriedade; `var` local de função não conta. É uma heurística sobre o texto. */
    private fun varInsideObject(src: String): Boolean {
        for (m in objectDecl.findAll(src)) {
            val open = src.indexOf('{', m.range.last)
            if (open < 0) continue
            var depth = 0
            var i = open
            while (i < src.length) {
                when (src[i]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                if (depth == 1 && startsVar(src, i)) return true
                i++
            }
        }
        return false
    }

    /** `var` de propriedade começando em [i], sem estar no meio de outra palavra. */
    private fun startsVar(
        src: String,
        i: Int,
    ): Boolean {
        if (i > 0 && (src[i - 1].isLetterOrDigit() || src[i - 1] == '_')) return false
        return varDecl.containsMatchIn(src.substring(i, minOf(src.length, i + 60)))
    }

    fun violations(files: Map<String, String>): List<String> {
        val out = mutableListOf<String>()
        for ((path, raw) in files) {
            val src = strip(raw)
            val domain = domainOf(path)

            // 1. protocol/ só enxerga platform/ e ele mesmo.
            if (path.startsWith("protocol/")) {
                for (m in imports.findAll(src)) {
                    val target = m.groupValues[1]
                    if (target.startsWith("$ROOT.") &&
                        !target.startsWith("$ROOT.platform.") &&
                        !target.startsWith("$ROOT.protocol.")
                    ) {
                        out += "$path: protocol/ não pode importar $target"
                    }
                }
            }

            // 2. Sem estado global mutável.
            if (topLevelVar.containsMatchIn(src)) out += "$path: var no topo do arquivo (estado global)"
            if (varInsideObject(src)) out += "$path: var no corpo de um object (estado global)"

            // 3. Tempo e aleatoriedade só entram pelas portas (platform/).
            if (domain != "platform") {
                for (token in forbiddenTime) {
                    if (src.contains(token)) {
                        out +=
                            "$path: usa $token fora de platform/ (use as portas HeartClock/DashCrypto)"
                    }
                }
            }

            // 4. Superfície pública enxuta para o Swift.
            for (line in src.lines()) {
                if (line.trimStart().startsWith("public ") && forbiddenInPublic.containsMatchIn(line)) {
                    out += "$path: API pública com tipo ruim para o Swift: ${line.trim()}"
                }
            }
        }
        return out
    }
}
