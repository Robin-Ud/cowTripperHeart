package br.com.cowdash.heart.nav

/** Uma parada no caminho: onde fica e como se chama. */
internal class Stop(
    val lat: Double,
    val lon: Double,
    val name: String,
)

/**
 * Paradas entre a posição e o destino, na ordem (a primeira é a próxima). No máximo [MAX_STOPS]; chegar a menos de
 * [REACHED_M] da primeira a tira da lista. Sem threads: o núcleo roda numa fila só.
 */
internal class Stops {
    private val list = ArrayList<Stop>()

    /** Acrescenta no fim. `false` (e nada muda) se a lista já está cheia. */
    fun add(stop: Stop): Boolean {
        if (list.size >= MAX_STOPS) return false
        list += stop
        return true
    }

    /** Tira a próxima parada. `false` se não havia. */
    fun removeNext(): Boolean {
        if (list.isEmpty()) return false
        list.removeAt(0)
        return true
    }

    fun clear() {
        list.clear()
    }

    val isEmpty: Boolean get() = list.isEmpty()

    /** Se a primeira parada está a menos de [REACHED_M] de ([lat], [lon]): tira da lista e devolve o nome dela. */
    fun reachedFirst(
        lat: Double,
        lon: Double,
    ): String? {
        val first = list.firstOrNull() ?: return null
        if (distance(lat, lon, first.lat, first.lon) >= REACHED_M) return null
        list.removeAt(0)
        return first.name
    }

    /** Troca a lista inteira (só as [MAX_STOPS] primeiras ficam). */
    fun replaceAll(stops: List<Stop>) {
        list.clear()
        list.addAll(stops.take(MAX_STOPS))
    }

    /** Posições (lat, lon) na ordem, no formato que o pedido de rota pede. */
    fun points(): List<Pair<Double, Double>> = list.map { it.lat to it.lon }

    fun names(): List<String> = list.map { it.name }

    internal companion object {
        const val MAX_STOPS = 11
        const val REACHED_M = 60.0
    }
}
