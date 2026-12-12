package br.com.cowdash.heart

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArchitectureTest {
    private fun sources(): Map<String, String> {
        val root = File("src/commonMain/kotlin/br/com/cowdash/heart")
        assertTrue(root.isDirectory, "não achei ${root.absolutePath}")
        return root
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
    }

    @Test
    fun `o codigo real respeita as regras`() {
        val files = sources()
        assertTrue(files.size > 5, "poucos arquivos lidos: ${files.keys}")
        assertEquals(emptyList(), ArchitectureRules.violations(files))
    }

    // Prova de que o guardião não passa em branco: cada amostra ruim precisa ser pega.
    @Test
    fun `protocol importando outro dominio e pego`() {
        val bad = mapOf("protocol/dash/X.kt" to "import br.com.cowdash.heart.nav.Geo\ninternal class X")
        assertTrue(ArchitectureRules.violations(bad).any { "protocol/ não pode importar" in it })
    }

    @Test
    fun `protocol importando platform e ele mesmo e aceito`() {
        val ok =
            mapOf(
                "protocol/dash/X.kt" to
                    "import br.com.cowdash.heart.platform.HeartClock\nimport br.com.cowdash.heart.protocol.dash.Tlv\n",
            )
        assertEquals(emptyList(), ArchitectureRules.violations(ok))
    }

    @Test
    fun `estado global e pego`() {
        assertTrue(ArchitectureRules.violations(mapOf("nav/A.kt" to "var contador = 0")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("nav/B.kt" to "internal object B { var x = 1 }")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("nav/C.kt" to "internal object C { val x = 1 }")).isEmpty())
    }

    @Test
    fun `var de funcao e de instancia nao e estado global mas var de object e`() {
        val local =
            listOf(
                "internal object L {",
                "    fun f(): Int {",
                "        var x = 1",
                "        x++",
                "        return x",
                "    }",
                "}",
            ).joinToString("\n")
        assertEquals(emptyList(), ArchitectureRules.violations(mapOf("nav/L.kt" to local)))
        val instance =
            listOf(
                "internal class M {",
                "    private var x = 0",
                "    private companion object {",
                "        const val Y = 1",
                "    }",
                "}",
            ).joinToString("\n")
        assertEquals(emptyList(), ArchitectureRules.violations(mapOf("nav/M.kt" to instance)))
        val inObject = "internal object N {\n    private var x = 0\n}"
        assertTrue(ArchitectureRules.violations(mapOf("nav/N.kt" to inObject)).isNotEmpty())
        val inCompanion = "internal class O {\n    companion object {\n        @Volatile var x = 0\n    }\n}"
        assertTrue(ArchitectureRules.violations(mapOf("nav/O.kt" to inCompanion)).isNotEmpty())
    }

    @Test
    fun `relogio e aleatorio fora das portas sao pegos`() {
        assertTrue(ArchitectureRules.violations(mapOf("nav/D.kt" to "val t = System.currentTimeMillis()")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("search/E.kt" to "val r = Random(1)")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("platform/F.kt" to "val t = System.nanoTime()")).isEmpty())
    }

    @Test
    fun `comentario que cita o proibido nao conta`() {
        val src = "/** nada de System.currentTimeMillis */\n// Random( aqui também\ninternal class G"
        assertEquals(emptyList(), ArchitectureRules.violations(mapOf("nav/G.kt" to src)))
    }

    @Test
    fun `tipos ruins na api publica sao pegos`() {
        assertTrue(ArchitectureRules.violations(mapOf("H.kt" to "public sealed class H")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("I.kt" to "public suspend fun f()")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("J.kt" to "public fun f(): UInt = 1u")).isNotEmpty())
        assertTrue(ArchitectureRules.violations(mapOf("K.kt" to "internal sealed class K")).isEmpty())
    }
}
