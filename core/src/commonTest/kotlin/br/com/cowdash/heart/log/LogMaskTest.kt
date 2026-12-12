package br.com.cowdash.heart.log

import kotlin.test.Test
import kotlin.test.assertEquals

class LogMaskTest {
    @Test
    fun `mascara com dois pontos`() {
        assertEquals("Pod **:**:**:**:5E:6F conectou", LogMask.mask("Pod AA:BB:CC:DD:5E:6F conectou"))
    }

    @Test
    fun `mascara com hifen sai com dois pontos`() {
        assertEquals("**:**:**:**:5E:6F", LogMask.mask("AA-BB-CC-DD-5E-6F"))
    }

    @Test
    fun `mascara minusculo`() {
        assertEquals("x **:**:**:**:5e:6f", LogMask.mask("x aa:bb:cc:dd:5e:6f"))
    }

    @Test
    fun `mascara dois macs na linha`() {
        assertEquals(
            "**:**:**:**:00:01 -> **:**:**:**:02:03",
            LogMask.mask("10:20:30:40:00:01 -> 11:22:33:44:02:03"),
        )
    }

    @Test
    fun `texto sem mac fica igual`() {
        assertEquals("nada de mais aqui", LogMask.mask("nada de mais aqui"))
    }

    @Test
    fun `hora nao e mascarada`() {
        assertEquals("10:31:05.123 ok", LogMask.mask("10:31:05.123 ok"))
        assertEquals("2026-12-02 10:31:05.123 ok", LogMask.mask("2026-12-02 10:31:05.123 ok"))
    }

    @Test
    fun `mascarar duas vezes da o mesmo resultado`() {
        val amostras =
            listOf(
                "Pod AA:BB:CC:DD:5E:6F conectou",
                "11:22:33:44:55:66:77:88:99:AA:BB:CC",
                "AA-BB-CC-DD-EE-FF-11-22-33-44-55-66-77",
                "",
                "sem nada",
            )
        for (s in amostras) {
            val uma = LogMask.mask(s)
            assertEquals(uma, LogMask.mask(uma), "não idempotente para: $s")
        }
    }

    @Test
    fun `sequencia longa de pares e mascarada ate estabilizar`() {
        // 12 pares: a 1a passada pega 1-6 e 7-12 separados
        assertEquals(
            "**:**:**:**:55:66:**:**:**:**:BB:CC",
            LogMask.mask("11:22:33:44:55:66:77:88:99:AA:BB:CC"),
        )
        // 10 pares: sobram 4 depois do 1º MAC e, já mascarado, 55..AA formam outro; a repetição pega
        assertEquals(
            "**:**:**:**:**:**:**:**:99:AA",
            LogMask.mask("11:22:33:44:55:66:77:88:99:AA"),
        )
    }

    @Test
    fun `nao lanca com vazio lixo emoji e texto enorme`() {
        assertEquals("", LogMask.mask(""))
        assertEquals("\u0000￿\n\t", LogMask.mask("\u0000￿\n\t"))
        assertEquals("📍🏍️ ação", LogMask.mask("📍🏍️ ação"))
        assertEquals("\uD83D", LogMask.mask("\uD83D")) // surrogate solto
        val enorme = "AA:BB:CC:DD:5E:6F ".repeat(20_000)
        val saida = LogMask.mask(enorme)
        assertEquals("**:**:**:**:5E:6F ".repeat(20_000), saida)
        LogMask.mask("a".repeat(500_000))
    }

    // Comportamento atual do Java: só MAC é escondido. O resto abaixo VAZA e fica registrado de propósito;
    // DIFERE do Android de propósito: lá coordenadas e e-mail vazam no log (repositório público).
    @Test
    fun `coordenadas com ponto negativas e com virgula sao mascaradas`() {
        assertEquals("fix **.**, **.**", LogMask.mask("fix -23.5505, -46.6333"))
        assertEquals("fix **.**; **.**", LogMask.mask("fix -23,5505; -46,6333"))
        assertEquals("lat=+**.**", LogMask.mask("lat=+0.000001"))
        assertEquals(
            "GET /route/v1/driving/**.**,**.**;**.**,**.**?overview=full",
            LogMask.mask("GET /route/v1/driving/-46.6333,-23.5505;-46.6400,-23.5600?overview=full"),
        )
    }

    @Test
    fun `numeros comuns do log nao sao confundidos com coordenada`() {
        assertEquals("Rota: 12,3 km em 5 min (v1.2.3)", LogMask.mask("Rota: 12,3 km em 5 min (v1.2.3)"))
    }

    @Test
    fun `email e mascarado`() {
        assertEquals("contato ***@*** ok", LogMask.mask("contato fulano.da+silva@exemplo.com.br ok"))
    }

    @Test
    fun `mascara com coordenada e idempotente`() {
        val once = LogMask.mask("fix -23.5505, -46.6333 de a@b.com")
        assertEquals(once, LogMask.mask(once))
    }

    // LIMITAÇÃO conhecida: não há como reconhecer endereço, nome de lugar ou telefone com segurança.
    // O núcleo não registra esses dados; quem usar o log deve evitá-los.
    @Test
    fun `endereco e telefone nao sao mascarados ainda`() {
        assertEquals("rua Augusta 100, São Paulo", LogMask.mask("rua Augusta 100, São Paulo"))
        assertEquals("+55 11 91234-5678", LogMask.mask("+55 11 91234-5678"))
    }
}
