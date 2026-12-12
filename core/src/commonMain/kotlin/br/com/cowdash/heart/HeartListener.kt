package br.com.cowdash.heart

/** Avisos do núcleo para o app. Chamados na mesma thread/fila que chamou o núcleo. */
public interface HeartListener {
    /** O painel aceitou a autenticação; já dá para mandar navegação. */
    public fun onAuthenticated()

    /** O painel recusou a autenticação [attempt] vez(es); [retrying] é falso depois da 5ª. */
    public fun onAuthRejected(
        code: Int,
        attempt: Int,
        retrying: Boolean,
    )

    /** O passo da navegação mudou (nova manobra ou distância). Use para mostrar a tela do app. */
    public fun onNavStep(step: NavStep)

    /** Chegou ao destino; o painel já recebeu o fim da navegação. */
    public fun onArrived()

    /** A moto chegou a uma parada do meio da rota; a rota seguinte será pedida em `needsRoute`. */
    public fun onStopReached(name: String)

    /**
     * O painel pediu a lista de pontos do [type] (10 posto, 11 restaurante, 12 Royal Enfield, 13 estacionamento,
     * 20 favoritos, 30 recentes). O app busca (`findNearby` nos tipos 10–13) ou lê os seus favoritos/recentes e
     * devolve com `sendPoiList`. Também é pedido o tipo 30 assim que o painel autentica.
     */
    public fun onPoiListRequested(type: Int)

    /** O painel escolheu um item da última lista: o app deve definir como destino. */
    public fun onPoiChosen(place: PoiPlace)

    /** O estado do Pod mudou: 0 desligado, 1 procurando, 2 conectando, 3 esperando PIN, 4 conectado. */
    public fun onPodState(state: Int)

    /** O Pod novo mostra um PIN na tela dele: peça ao usuário e chame `podSendPin`. */
    public fun onPodNeedPin()

    /** O Tripper aceitou o PIN e continuou conectado: guarde este aparelho como pareado. */
    public fun onPodPaired()

    /** O Tripper esqueceu este celular: apague o pareamento guardado (a próxima conexão pede PIN). */
    public fun onPodPairingLost()

    /** O núcleo quer a conexão refeita: feche o GATT e chame `podDisconnected`. */
    public fun onPodReconnect(reason: String)

    /** A cada minuto gravando um rolê: salve este [json] parcial (ele sobrevive a um fechamento do app). */
    public fun onTripSnapshot(json: String)
}
