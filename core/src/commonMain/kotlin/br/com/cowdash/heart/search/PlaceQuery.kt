package br.com.cowdash.heart.search

/** Um par latitude/longitude lido de um texto. */
internal class Coords(
    val lat: Double,
    val lon: Double,
)

private const val ACCENTED = "ÀÁÂÃÄÅàáâãäåÈÉÊËèéêëÌÍÎÏìíîïÒÓÔÕÖòóôõöÙÚÛÜùúûüÇçÑñ"
private val PLAIN_OF_ACCENTED =
    "a".repeat(12) + "e".repeat(8) + "i".repeat(8) + "o".repeat(10) + "u".repeat(8) + "cc" + "nn"

/**
 * Minúsculas e sem acento ("Tubarão" vira "tubarao"), sem depender do idioma do aparelho: só tabelas fixas.
 * Marcas combinantes (texto já decomposto) também somem.
 */
internal fun fold(text: String): String {
    val out = StringBuilder(text.length)
    for (ch in text) {
        when {
            ch in 'A'..'Z' -> out.append(ch + ('a' - 'A'))
            ch.code in 0x0300..0x036F -> Unit
            else -> {
                val at = ACCENTED.indexOf(ch)
                out.append(if (at >= 0) PLAIN_OF_ACCENTED[at] else ch.lowercaseChar())
            }
        }
    }
    return out.toString()
}

/** Tratamento da consulta digitada: abreviações, links, coordenadas, cidade e o que dizer quando não serve. */
internal object PlaceQuery {
    private val coordsPattern = Regex("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})")
    private val linkPattern = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val spaces = Regex("\\s+")
    private val wordsInPlace = Regex("[^a-z0-9]+")
    private val onlyLetters = Regex("[a-z]+")
    private const val KEPT_PUNCTUATION = ",.ºª°'-"

    /** Abreviações que valem com ou sem ponto ("av", "av."). */
    private val looseAbbreviations =
        mapOf(
            "av" to "avenida",
            "r" to "rua",
            "estr" to "estrada",
            "pca" to "praça",
            "pc" to "praça",
            "tv" to "travessa",
            "dr" to "doutor",
            "dra" to "doutora",
            "prof" to "professor",
            "profa" to "professora",
            "eng" to "engenheiro",
            "gen" to "general",
            "cel" to "coronel",
            "pres" to "presidente",
            "sta" to "santa",
            "sto" to "santo",
        )

    /** Abreviações curtas que também são palavras ("cap" é boné?): só valem com ponto. */
    private val dottedAbbreviations =
        mapOf(
            "cap" to "capitão",
            "ten" to "tenente",
            "mal" to "marechal",
            "alm" to "almirante",
            "des" to "desembargador",
            "pe" to "padre",
        )

    /** "mercado aqui perto": pedido de proximidade (já dobradas, na ordem em que são testadas). */
    private val nearPhrases =
        listOf(
            listOf("aqui", "por", "perto"),
            listOf("aqui", "perto"),
            listOf("por", "perto"),
            listOf("perto", "de", "mim"),
            listOf("mais", "perto"),
            listOf("mais", "proximo"),
            listOf("proximo", "de", "mim"),
        )

    private fun tokens(text: String): List<String> {
        val clean = StringBuilder(text.length)
        for (ch in text) {
            clean.append(if (ch.isLetterOrDigit() || ch.isWhitespace() || ch in KEPT_PUNCTUATION) ch else ' ')
        }
        return clean.split(spaces).filter { it.isNotEmpty() }
    }

    private fun expandWord(word: String): String {
        val key = fold(word)
        val base = key.removeSuffix(".")
        return looseAbbreviations[base] ?: (if (key.endsWith(".")) dottedAbbreviations[base] else null) ?: word
    }

    /** Quantas palavras da frase de proximidade começam em [at] (0 se nenhuma). */
    private fun nearPhraseLength(
        folded: List<String>,
        at: Int,
    ): Int =
        nearPhrases
            .firstOrNull { phrase -> phrase.indices.all { folded.getOrNull(at + it) == phrase[it] } }
            ?.size ?: 0

    /**
     * "av" vira "avenida", "r." vira "rua", "dr." vira "doutor" (o mapa guarda o nome por extenso) e
     * "aqui perto" some (a posição já vai na busca; sozinho virava um povoado no Pará).
     */
    fun expand(query: String): String {
        val words = tokens(query)
        val folded = words.map { fold(it) }
        val out = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val skip = nearPhraseLength(folded, i)
            val sra = folded.getOrNull(i + 1)?.removeSuffix(".") == "sra"
            when {
                skip > 0 -> i += skip
                folded[i].removeSuffix(".") in setOf("nsra", "n.sra") -> {
                    out += "nossa senhora"
                    i++
                }
                folded[i].removeSuffix(".") == "n" && sra -> {
                    out += "nossa senhora"
                    i += 2
                }
                else -> {
                    out += expandWord(words[i])
                    i++
                }
            }
        }
        return out.joinToString(" ")
    }

    /** A consulta pede "perto" ("mercado aqui perto")? Lido antes do [expand], que apaga essas palavras. */
    fun nearIntent(query: String): Boolean {
        val folded = tokens(query).map { fold(it) }
        return folded.indices.any { nearPhraseLength(folded, it) > 0 }
    }

    /** Coordenadas coladas no texto ("-22.90680,-43.17290"), com pelo menos 3 casas; `null` se não houver ou fora da faixa. */
    fun parseCoords(text: String): Coords? {
        val m = coordsPattern.find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) Coords(lat, lon) else null
    }

    /** Tira links e linhas vazias do texto compartilhado pelo Maps; fica com o nome/endereço, separado por vírgula. */
    fun cleanQuery(text: String): String =
        text
            .split('\n')
            .map { it.replace(linkPattern, "").trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")

    /**
     * Explica por que a consulta não serve; `null` se dá para buscar. Não chama a rede.
     * [cleaned] = texto sem links; [q] = o mesmo já normalizado (abreviações e "aqui perto" tirados).
     */
    fun queryProblem(
        cleaned: String,
        q: String,
    ): String? =
        when {
            cleaned.isEmpty() ->
                "Não achei nome nem endereço nesse texto (só um link, sem coordenadas). " +
                    "Digite o nome do lugar ou a rua e o número."
            q.isEmpty() -> "Diga o que procura, como \"mercado aqui perto\". Só \"aqui perto\" não diz o lugar."
            q.length < 2 -> "Digite pelo menos 2 letras do nome do lugar ou da rua."
            else -> null
        }

    /** Consulta com vírgula ou número é endereço ("Rua X 120, Recife"): vale mesmo longe da moto. */
    fun reserveAcceptsFar(q: String): Boolean = q.contains(',') || q.any { it.isDigit() }

    /**
     * A cidade ou o bairro digitados depois da 1ª vírgula ("Rio Sul, Tubarão") estão no lugar achado?
     * Sem vírgula não há o que conferir. Só conta palavra de 3 letras ou mais e sem número (UF, número
     * da casa e CEP ficam de fora), e tem que aparecer inteira; acento e maiúsculas não importam.
     */
    fun localityMatches(
        q: String,
        place: String,
    ): Boolean {
        val comma = q.indexOf(',')
        if (comma < 0) return true
        val have = fold(place).split(wordsInPlace).toSet()
        return fold(q.substring(comma + 1))
            .split(wordsInPlace)
            .filter { it.length >= 3 && it != "das" && it != "dos" && onlyLetters.matches(it) }
            .all { it in have }
    }

    /** Os 3 primeiros pedaços do nome ("Shopping X, Bairro, Cidade, ..."), para caber na mensagem. */
    fun shortPlace(name: String): String = name.split(',').take(3).joinToString(", ") { it.trim() }
}
