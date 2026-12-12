package br.com.cowdash.heart.poi

/** Última lista mandada ao painel para cada tipo, para resolver a escolha dele pelo índice. Uma instância por serviço. */
internal class PoiLists {
    private val lists = mutableMapOf<Int, List<PoiPlaceData>>()

    /** Guarda [list] como a última do [type] (troca a anterior). */
    fun put(
        type: Int,
        list: List<PoiPlaceData>,
    ) {
        lists[type] = list.toList()
    }

    /** O item [index] da última lista do [type]; `null` se não há lista ou o índice está fora dela. */
    fun choose(
        type: Int,
        index: Int,
    ): PoiPlaceData? = lists[type]?.getOrNull(index)
}
