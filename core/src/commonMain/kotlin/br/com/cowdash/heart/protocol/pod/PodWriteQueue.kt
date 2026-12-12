package br.com.cowdash.heart.protocol.pod

import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HeartScheduler
import br.com.cowdash.heart.platform.HeartTask
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.PodTransport
import br.com.cowdash.heart.platform.PodWrite

/** Erro permanente de escrita: avisado uma vez por conexão, a fila já foi esvaziada. */
internal interface PodFatal {
    fun onFatal(why: String)
}

/**
 * ESSENTIAL (PIN, ligação...) nunca é descartado (se o Bluetooth não destrava, a conexão é refeita);
 * SCREEN só vale o último; OTHER é o resto.
 */
internal enum class PodKind { ESSENTIAL, SCREEN, OTHER }

/**
 * Fila de escrita BLE para o Pod, com transporte, agendador, relógio e log injetados. O BLE só aceita
 * uma escrita por vez: o próximo pacote só sai quando o anterior devolve o retorno ([onWriteDone])
 * ou é dado como preso ([checkStuck]).
 */
internal class PodWriteQueue(
    private val transport: PodTransport,
    private val scheduler: HeartScheduler,
    private val clock: HeartClock,
    private val log: LogSink,
    private val fatal: PodFatal,
) {
    private class Item(
        val packet: ByteArray,
        val kind: PodKind,
    )

    private val queue = ArrayList<Item>()
    private var connection: Int? = null
    private var writing = false
    private var writeStartedAt = 0L
    private var lastLoggedStatus = 0
    private var retries = 0
    private var busyLogged = false
    private var fatalCalled = false

    /** Única tarefa de repetição: nunca há mais de uma repetição pendente. */
    private val retry =
        object : HeartTask {
            override fun run() {
                pump()
            }
        }

    /** Nova conexão: guarda o identificador, limpa a fila. */
    fun attach(connection: Int) {
        this.connection = connection
        reset()
        lastLoggedStatus = 0
        busyLogged = false
        fatalCalled = false
    }

    /** Conexão acabou: sem conexão, a fila fica vazia e ignora o que chegar. */
    fun detach() {
        connection = null
        reset()
    }

    private fun reset() {
        queue.clear()
        writing = false
        retries = 0
        scheduler.cancel(retry)
    }

    fun enqueue(
        packet: ByteArray,
        kind: PodKind,
    ) {
        if (connection == null) return
        if (kind == PodKind.SCREEN) {
            // Só vale a última tela: troca a que já espera na fila, no mesmo lugar.
            for (i in queue.indices) {
                if (queue[i].kind == PodKind.SCREEN) {
                    queue[i] = Item(packet, kind)
                    pump()
                    return
                }
            }
        }
        // ESSENTIAL não tem limite: são poucos, vêm de eventos (PIN, retomada, ligação) e a fila zera a cada conexão.
        if (kind != PodKind.ESSENTIAL && queue.size >= QUEUE_MAX) {
            val oldest = queue.indexOfFirst { it.kind != PodKind.ESSENTIAL }
            if (oldest < 0) return // só há essenciais: descarta o que está entrando
            queue.removeAt(oldest)
        }
        queue.add(Item(packet, kind))
        pump()
    }

    /** Retorno da escrita. Retorno de outra conexão (velha) é ignorado. */
    fun onWriteDone(
        connection: Int,
        status: Int,
    ) {
        if (this.connection != connection) return
        if (status != 0 && status != lastLoggedStatus) {
            lastLoggedStatus = status
            log.line("Pod: escrita falhou (status $status)")
        }
        writing = false
        pump()
    }

    /** Chamado a cada 1 s: destrava escrita que nunca devolveu retorno. */
    fun checkStuck() {
        if (writing && clock.nowMs() - writeStartedAt > WRITE_STUCK_MS) {
            writing = false
            pump()
        }
    }

    fun size(): Int = queue.size

    fun isWriting(): Boolean = writing

    private fun pump() {
        if (writing || queue.isEmpty() || connection == null) return
        val item = queue.removeAt(0)
        when (transport.write(item.packet)) {
            PodWrite.OK -> {
                retries = 0
                writing = true
                writeStartedAt = clock.nowMs()
            }
            PodWrite.BUSY -> onBusy(item)
            else -> failFatal()
        }
    }

    /** Pilha do Bluetooth ocupada: tenta de novo daqui a pouco, no máximo [RETRY_MAX] vezes. */
    private fun onBusy(item: Item) {
        queue.add(0, item)
        retries++
        if (retries > RETRY_MAX && item.kind == PodKind.ESSENTIAL) {
            // Nunca descarta PIN/retomada/ligação: perder um deles em silêncio deixa o app achando
            // que pareou. Trata como erro permanente: esvazia a fila e pede para reconectar.
            log.line("Pod: Bluetooth ocupado há 1 s com pacote essencial, reconectando")
            failFatal()
            return
        }
        if (retries > RETRY_MAX) {
            queue.removeAt(0)
            retries = 0
            if (!busyLogged) {
                busyLogged = true
                log.line("Pod: Bluetooth ocupado há 1 s, pacote descartado")
            }
        }
        if (queue.isNotEmpty()) {
            scheduler.cancel(retry)
            scheduler.schedule(RETRY_MS, retry)
        }
    }

    /** Erro permanente: esvazia a fila, para as repetições e avisa uma vez por conexão. */
    private fun failFatal() {
        queue.clear()
        retries = 0
        scheduler.cancel(retry)
        if (!fatalCalled) {
            fatalCalled = true
            fatal.onFatal("erro permanente de escrita")
        }
    }

    companion object {
        const val QUEUE_MAX = 6
        const val RETRY_MS = 50L

        /** 20 tentativas de 50 ms: ~1 s de Bluetooth ocupado e o pacote comum é descartado (o essencial derruba a conexão). */
        const val RETRY_MAX = 20
        const val WRITE_STUCK_MS = 1_500L
    }
}
