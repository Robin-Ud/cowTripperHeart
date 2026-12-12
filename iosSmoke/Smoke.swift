// Teste de fumaça do lado Swift: confere que a API do núcleo é usável do Swift (nomes, tipos e nulabilidade).
// Só verifica os tipos (swiftc -typecheck) contra o XCFramework gerado no CI do macOS; não roda a moto.
// Ainda não foi compilado: o primeiro job macOS do CI é quem confirma estes nomes.
import CowHeart
import Foundation

private func kotlin(_ bytes: [UInt8]) -> KotlinByteArray {
    let out = KotlinByteArray(size: Int32(bytes.count))
    for (i, b) in bytes.enumerated() { out.set(index: Int32(i), value: Int8(bitPattern: b)) }
    return out
}

private func swiftBytes(_ array: KotlinByteArray) -> [UInt8] {
    (0..<array.size).map { UInt8(bitPattern: array.get(index: $0)) }
}

private final class Transport: DashTransport {
    var sent: [[UInt8]] = []
    func send(bytes: KotlinByteArray) { sent.append(swiftBytes(bytes)) }
}

private final class Crypto: DashCrypto {
    func randomBytes(count: Int32) -> KotlinByteArray { kotlin([UInt8](repeating: 7, count: Int(count))) }
    func rsaPkcs1Encrypt(modulus: KotlinByteArray, exponent: KotlinByteArray, plain: KotlinByteArray) -> KotlinByteArray? {
        plain
    }
}

private final class Relogio: HeartClock {
    func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    func epochMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    func timeOfDay() -> TimeOfDay { TimeOfDay(hour: 9, minute: 5, second: 7) }
    func sleepMs(ms: Int64) { Thread.sleep(forTimeInterval: Double(ms) / 1000) }
}

private final class Rede: HttpFetcher {
    func get(url: String, timeoutMs: Int32) -> HttpResult { HttpResult(body: nil, error: "sem rede no teste") }
}

private final class PodBle: PodTransport {
    var written: [[UInt8]] = []
    func write(packet: KotlinByteArray) -> Int32 {
        written.append(swiftBytes(packet))
        return PodWrite.shared.OK
    }
}

private final class Agenda: HeartScheduler {
    func schedule(delayMs: Int64, task: HeartTask) { task.run() }
    func cancel(task: HeartTask) {}
}

private final class Log: LogSink {
    func line(text: String) { print(text) }
}

private final class Ouvinte: HeartListener {
    func onAuthenticated() { print("autenticado") }
    func onAuthRejected(code: Int32, attempt: Int32, retrying: Bool) { print("recusado \(attempt)") }
    func onNavStep(step: NavStep) { print("seta \(step.maneuver) em \(step.metersToTurn) m") }
    func onArrived() { print("chegou") }
    func onStopReached(name: String) { print("parada \(name)") }
    func onPoiListRequested(type: Int32) { print("painel pediu a lista \(type)") }
    func onPoiChosen(place: PoiPlace) { print("painel escolheu \(place.label)") }
    func onPodState(state: Int32) { print("pod \(state)") }
    func onPodNeedPin() { print("pod pede pin") }
    func onPodPaired() { print("pod pareado") }
    func onPodPairingLost() { print("pod esqueceu o pareamento") }
    func onPodReconnect(reason: String) { print("pod reconectar: \(reason)") }
    func onTripSnapshot(json: String) { print("rolê parcial") }
}

let transport = Transport()
let pod = PodBle()
let heart = CowHeart(transport: transport, crypto: Crypto(), clock: Relogio(), http: Rede(), log: Log(), listener: Ouvinte(), podTransport: pod, scheduler: Agenda())
heart.connect(ssid: "RE_Teste", deviceName: "iPhone de teste")
precondition(transport.sent.count == 9, "a abertura deve ter 9 quadros")
precondition(!heart.isAuthenticated, "não pode estar autenticado antes do painel responder")
heart.onPacket(data: kotlin([0, 8, 0, 0, 0, 0, 0, 0]), fromIp: "192.168.1.1", fromPort: 2000)

// Navegação: destino, pedido de rota em duas filas (aqui sem rede, então a rota falha com erro legível).
let aqui = LocationFix(lat: -22.9, lon: -43.2, bearingDeg: 90, speedMs: 10, accuracyM: 5, altitudeM: Double.nan, measuredAtMs: 0)
precondition(heart.setDestination(lat: -22.8985, lon: -43.1975), "destino válido")
let saida = heart.onLocation(fix: aqui)
precondition(saida.needsRoute && !saida.arrived, "sem rota ainda: pede o cálculo")
if let pedido = heart.beginRouteRequest(from: aqui) {
    let resposta = heart.computeRoute(request: pedido)
    precondition(resposta.error != nil, "sem rede a rota falha com erro")
    precondition(!heart.deliverRoute(response: resposta), "rota que falhou não é entregue")
}
let achados = heart.suggest(query: "Avenida Brasil", near: aqui)
precondition(achados.error != nil && achados.items.isEmpty, "sem rede a busca devolve erro")
precondition(heart.addStop(lat: -22.8995, lon: -43.199, name: "Parada"), "parada com destino")
precondition(heart.stops().count == 1, "uma parada")
let conexao = heart.podConnected(paired: false)
heart.podWriteDone(connection: conexao, status: 0)
precondition(!pod.written.isEmpty, "o pod recebeu o pedido de pin")
precondition(heart.loadSpeedCameras(json: "lixo") == -1, "base de radares ruim é recusada")
heart.tick()
heart.stopNavigation()
heart.disconnect()
