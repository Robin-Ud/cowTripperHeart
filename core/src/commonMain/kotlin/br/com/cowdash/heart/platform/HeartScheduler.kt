package br.com.cowdash.heart.platform

/** Uma tarefa que o núcleo pede para rodar mais tarde. */
public interface HeartTask {
    public fun run()
}

/**
 * Agenda tarefas curtas do núcleo (repetição de escrita em 50 ms, intervalos do handshake do Pod).
 * O app roda cada tarefa **na fila principal**, depois de [schedule]`.delayMs` ms.
 */
public interface HeartScheduler {
    public fun schedule(
        delayMs: Long,
        task: HeartTask,
    )

    /** Cancela as execuções ainda pendentes de [task]. */
    public fun cancel(task: HeartTask)
}
