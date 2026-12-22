# Architektur- & Sicherheitsrecherche: Modul 1.7 **Ordo Bridge (MCP)** & Modul 1.8 **Ordo Desktop**

> **Projektkontext:** **Ordo** ([github.com/BEKO2210/ordo](https://github.com/BEKO2210/ordo)) ist eine Open-Source-Android-App unter **GNU GPL-3.0** (Kotlin, Views, AES-256-GCM-Vault, Media3/FFmpeg, lokale KI über `llama.cpp` mit Qwen3.5-4B, ohne Werbung und Tracking).
> **Lizenz-Grundregel für alle folgenden Bausteine:** Laut [FSF-Lizenzliste](https://www.gnu.org/licenses/license-list.html) und [Apache Software Foundation](https://www.apache.org/licenses/GPL-compatibility.html) sind **Apache-2.0**, **MIT**, **BSD**, **LGPL-3.0**, **MPL-2.0** (über Abschnitt 3.3) sowie **GPL-2.0-or-later** mit **GPL-3.0** kompatibel; **GPL-2.0-only** ist inkompatibel, und **AGPL-3.0** (z. B. RustDesk) zwingt bei direkter Übernahme zu AGPL-3.0-Netzwerk-Copyleft ([gnu.org](https://www.gnu.org/licenses/license-list.html)).

---

## (a) Bestehende Phone-to-Agent- & Desktop-Bridges und deren Sicherheit

### 1. Übersicht & Lizenz-/Sicherheitsvergleich

| Lösung | Typ | Aktuelle Version | Lizenz (am Ursprung geprüft) | GPL-3.0-kompatibel? | Transport & Krypto | Zentrale Sicherheitsbefunde |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **[mobile-next/mobile-mcp](https://github.com/mobile-next/mobile-mcp)** | Phone-to-Agent (MCP) | aktiv (GitHub) | **Apache-2.0** ([GitHub](https://github.com/mobile-next/mobile-mcp)) | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | Host-PC $\rightarrow$ ADB / UIAutomator / WebDriverAgent | Volle UI-Steuerung ohne eigene On-Device-Freigabe; Risiko von unbeabsichtigtem Tippen/Ablesen sensibler Felder ([GitHub](https://github.com/mobile-next/mobile-mcp)). |
| **[us-all/android-mcp-server](https://github.com/us-all/android-mcp-server)** / ADB-MCPs | Phone-to-Agent (MCP) | aktiv (GitHub) | **MIT** / **Apache-2.0** ([GitHub](https://github.com/us-all/android-mcp-server)) | Ja | Host-PC $\rightarrow$ ADB | Zweistufige Trennung über `ANDROID_MCP_ALLOW_WRITE=true`; läuft aber auf dem Host via ADB, nicht nativ als geschützter On-Device-Server ([GitHub](https://github.com/us-all/android-mcp-server)). |
| **[KDE Connect](https://invent.kde.org/network/kdeconnect-kde)** | Phone $\leftrightarrow$ Desktop | Desktop $\ge$ `25.12`, Android $\ge$ `1.34.4` ([KDE Advisory](https://kde.org/info/security/advisory-20251128-1.txt)) | **GPL-2.0-or-later** (Teile LGPL) ([KDE](https://invent.kde.org/network/kdeconnect-kde)) | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | UDP-Discovery + TCP/TLS (Protokoll v8) ([KDE](https://kde.org/info/security/advisory-20250418-2.txt)) | **3 CVEs in 2025:** `CVE-2025-66270` (kritischer Auth-Bypass/Impersonation), `CVE-2025-32898` (Brute-Force auf 8-Zeichen-Code), `CVE-2025-32900` (UDP-Spoofing) ([KDE](https://kde.org/info/security/advisory-20251128-1.txt)). |
| **[LocalSend](https://github.com/localsend/localsend)** | Lokaler Dateitransfer | **v1.19.0** ([Releases](https://github.com/localsend/localsend/releases)) | **Apache-2.0** ([GitHub](https://github.com/localsend/localsend)) | Ja | REST über HTTPS/TLS (Port `53317`) + UDP-Multicast `224.0.0.167:53317` ([Protocol](https://github.com/localsend/protocol)) | Dynamisch erzeugte selbstsignierte TLS-Zertifikate mit SHA-256-Fingerprint und optionaler PIN-Prüfung; kein Cloud-Server ([GitHub](https://github.com/localsend/protocol)). |
| **[Syncthing](https://github.com/syncthing/syncthing)** | P2P-Dateisync | **v2.2.0** ([Releases](https://github.com/syncthing/syncthing/releases)) | **MPL-2.0** ([GitHub](https://github.com/syncthing/syncthing)) | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | Block Exchange Protocol (BEP) über **TLS 1.2/1.3** mit PFS ([Docs](https://docs.syncthing.net/users/security.html)) | Device-ID = SHA-256-Fingerprint des selbstsignierten TLS-Zertifikats; striktes Pinning ohne CA; E2EE auch über Relays ([Docs](https://docs.syncthing.net/specs/bep-v1.html)). |
| **[scrcpy](https://github.com/Genymobile/scrcpy)** | Screen-Mirroring & Input | **v3.3.4** ([Releases](https://github.com/Genymobile/scrcpy/releases)) | **Apache-2.0** ([GitHub](https://github.com/Genymobile/scrcpy)) | Ja | ADB-Tunnel (USB oder TCP/IP), `MediaCodec` (H.264/H.265/AV1) ([GitHub](https://github.com/Genymobile/scrcpy)) | 35–70 ms Latenz per USB ([GitHub](https://github.com/Genymobile/scrcpy)); setzt aber aktiviertes USB-/Wireless-Debugging (ADB) voraus, was eine starke Systemberechtigung darstellt. |
| **[Microsoft Phone Link](https://support.microsoft.com/en-us/topic/phone-link-requirements-and-setup-cd2a1ee7-75a7-66a6-9d4e-bf22e735f9e3)** | Phone $\leftrightarrow$ Windows | Proprietär (Windows/Android) | **Proprietär** ([Microsoft](https://support.microsoft.com/en-us/topic/phone-link-requirements-and-setup-cd2a1ee7-75a7-66a6-9d4e-bf22e735f9e3)) | Nein | TLS über **Microsoft-Cloud-Relay** (Android) + Bluetooth (Anrufe) ([ctrl.blog](https://www.ctrl.blog/entry/phone-link-cloud-relay.html)) | Persönlicher Microsoft-Account (MSA) zwingend; Benachrichtigungen/SMS/Clipboard laufen selbst im selben WLAN transient über Microsoft-Server ([ctrl.blog](https://www.ctrl.blog/entry/phone-link-cloud-relay.html)); daher von vielen Unternehmen blockiert. |

### 2. Konkrete Sicherheits-Lektionen für Ordo

1. **KDE Connect als mahnendes Protokoll-Beispiel (2025):**
   - **`CVE-2025-32898`** ([KDE Advisory 2025-04-18-1](https://kde.org/info/security/advisory-20250418-1.txt)): Der statische 8-Zeichen-Verifikationscode beim Pairing ließ sich per Brute-Force kollidieren; Behoben erst durch Zeitbindung.
   - **`CVE-2025-32900`** ([KDE Advisory 2025-04-18-2](https://kde.org/info/security/advisory-20250418-2.txt)): Unauthentifizierte UDP-Broadcasts erlaubten Spoofing von Gerätenamen/Typen im WLAN.
   - **`CVE-2025-66270`** ([KDE Advisory 2025-11-28-1](https://kde.org/info/security/advisory-20251128-1.txt), [CVE.org](https://www.cve.org/CVERecord?id=CVE-2025-66270)): Kritischer Authentifizierungs-Bypass in Protokoll v8 (Desktop `25.04`–`<25.12`, Android `1.33.0`–`<1.34.4`, GSConnect `59`–`<68`): Die `deviceId` aus dem initialen unverschlüsselten Discovery-Paket wurde nicht gegen die `deviceId` nach dem TLS-Handshake abgeglichen – ein Angreifer im WLAN konnte sich als bereits gekoppeltes Gerät ausgeben.
   - **Konsequenz für Ordo:** Niemals Identitätsdaten aus unverschlüsseltem Discovery übernehmen. Die kryptografische Geräteidentität **muss** ausschließlich aus dem verifizierten mTLS-Clientzertifikat (wie bei [Syncthing](https://docs.syncthing.net/users/security.html)) abgeleitet werden.
2. **Bestehende Android-MCP-Server lösen das falsche Problem für Ordo:** Tools wie [mobile-next/mobile-mcp](https://github.com/mobile-next/mobile-mcp) oder [CursorTouch/Android-MCP](https://github.com/CursorTouch/Android-MCP) sind Entwicklungs-/UI-Test-Treiber, die über ADB vom PC aus blind auf den Bildschirm tippen. **Ordo Bridge** hat dagegen direkten, typisierten Zugriff auf Ordos eigene Module (Dateien, Notizen, PDF, Bilder, Transkripte, Metadaten) ohne ADB – und genau dadurch die Chance, feingranulare Berechtigungen, Vault-Ausschluss und On-Device-Bestätigungen direkt im Android-Prozess zu erzwingen.
3. **Abgrenzung zu Phone Link:** Kein Cloud-Relay, kein Account-Zwang, strikt Local-First (LAN/USB, optional später privates WireGuard/Tailscale des Nutzers) ([ctrl.blog](https://www.ctrl.blog/entry/phone-link-cloud-relay.html)).

---

## (b) Relevante MCP-Spezifikationsdetails & wissenschaftliche Prompt-Injection-Abwehr

### 1. Maßgebliche MCP-Spezifikation (Revisionen `2025-03-26` bis `2026-07-28`)

Die offizielle MCP-Spezifikation ([modelcontextprotocol.io/specification](https://modelcontextprotocol.io/specification/)) hat zwischen März 2025 und Juli 2026 tiefgreifende Architektur- und Sicherheitsänderungen durchlaufen:

* **Transports & Stateless Streamable HTTP:**
  * Seit `2025-03-26` ersetzt **Streamable HTTP** das veraltete HTTP+SSE-Muster ([MCP Changelog 2025-03-26](https://modelcontextprotocol.io/specification/2025-03-26/changelog)).
  * Die aktuelle Hauptrevision **`2026-07-28`** macht den Kern vollständig **stateless**: `Mcp-Session-Id` und der zustandsbehaftete `initialize`/`notifications/initialized`-Handshake wurden entfernt; jeder Request trägt Protokollversion und Client-Capabilities im `_meta`-Feld (`io.modelcontextprotocol/protocolVersion`, `io.modelcontextprotocol/clientCapabilities`), ergänzt um das verpflichtende **`server/discover`**-RPC sowie HTTP-Routing-Header (`Mcp-Method`, `Mcp-Name`) und Cache-Hints (`ttlMs`, `cacheScope`) ([MCP Spec](https://modelcontextprotocol.io/specification/)).
  * **Praxis-Hinweis für Ordo Bridge:** Da viele Desktop-Clients (Claude Desktop, Cursor, VS Code) eine Übergangsphase zwischen `2025-06-18`/`2025-11-25` und `2026-07-28` haben, sollte Ordo Bridge über Version-Negotiation sowohl `2025-11-25` (Streamable HTTP) als auch `2026-07-28` unterstützen.
  * **Pflichtschutz gegen DNS-Rebinding:** Die MCP-Transport-Spec schreibt vor, dass Streamable-HTTP-Server den **`Origin`-Header** jeder Anfrage strikt gegen eine Allowlist prüfen und bei fehlendem/ungültigem Origin **HTTP `403 Forbidden`** zurückgeben müssen; lokale Server sollen standardmäßig nur an `127.0.0.1` binden ([MCP Transports](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)).
* **Authentifizierung & Autorisierung:**
  * Seit `2025-03-26` standardisiert MCP **OAuth 2.1** auf Transport-Ebene ([MCP Authorization](https://modelcontextprotocol.io/specification/2025-03-26/basic/authorization)).
  * `2025-06-18` klassifiziert MCP-Server explizit als **OAuth Resource Server** mit **Protected Resource Metadata ([RFC 9728](https://datatracker.ietf.org/doc/rfc9728/))** und verpflichtet Clients zur Nutzung von **Resource Indicators ([RFC 8707](https://datatracker.ietf.org/doc/rfc8707/))**, um Token-Hijacking/Token-Passthrough zu verhindern ([MCP Changelog 2025-06-18](https://modelcontextprotocol.io/specification/2025-06-18/changelog)).
  * `2025-11-25` ergänzt **OpenID Connect Discovery 1.0**, **Incremental Scope Consent** über `WWW-Authenticate` (`SEP-835`) und **OAuth Client ID Metadata Documents** (`SEP-991`) ([MCP Changelog 2025-11-25](https://modelcontextprotocol.io/specification/2025-11-25/changelog)).
  * **Umsetzung auf dem Smartphone:** Ordo Bridge fungiert im LAN/USB gleichzeitig als lokaler OAuth-2.1-Token-Aussteller (gebunden an das per **SPAKE2 ([RFC 9382](https://datatracker.ietf.org/doc/rfc9382/)) + TLS 1.3 mTLS** gekoppelte Desktop-Gerät) mit kurzlebigen, scope-gebundenen Bearer-Tokens (`ordo:files:read`, `ordo:notes:write` etc.) und `RFC 8707`-Audience-Prüfung.
* **Elicitation & Bestätigungen (Human-in-the-Loop):**
  * Elicitation wurde in `2025-06-18` (Form-Mode mit JSON-Schema) eingeführt, in `2025-11-25` um **URL-Mode (`SEP-1036`)** erweitert ([MCP Changelog 2025-11-25](https://modelcontextprotocol.io/specification/2025-11-25/changelog)) und in `2026-07-28` auf **Multi Round-Trip Requests (MRTR)** mit `input_required` und `inputResponses` umgestellt ([MCP Spec](https://modelcontextprotocol.io/specification/)).
  * **Kritische Sicherheitsgrenze:** MCP-Elicitation läuft *über den MCP-Client*. Wenn der KI-Agent oder Desktop-Host kompromittiert ist, könnte er eine Client-seitige Bestätigung selbst beantworten. Deshalb darf MCP-Elicitation bei Ordo Bridge **nur** für harmlose Parameter-Rückfragen genutzt werden; jede schreibende, löschende oder sensible Aktion erfordert eine **Out-of-Band-Bestätigung direkt auf dem Smartphone** (Android `BiometricPrompt` mit hardwaregebundenem `CryptoObject` im Android Keystore/StrongBox, siehe [Android Keystore Docs](https://developer.android.com/privacy-and-security/keystore)).
* **Tool Annotations:**
  * Seit `2025-03-26` definieren Tools vier optionale Hinweise: `readOnlyHint`, `destructiveHint`, `idempotentHint` und `openWorldHint` ([MCP Tools](https://modelcontextprotocol.io/specification/2025-03-26/server/tools)).
  * Die Spezifikation betont ausdrücklich, dass Annotations **untrusted metadata** sind, Clients bei fehlenden Angaben konservative Defaults (`destructiveHint = true`, `openWorldHint = true`) annehmen und sich niemals als alleinige Sicherheitsgrenze darauf verlassen dürfen ([MCP Tools](https://modelcontextprotocol.io/specification/2025-03-26/server/tools)).
* **Offizielle Kotlin-SDK-Basis für Ordo:**
  * **`modelcontextprotocol/kotlin-sdk`** Version **`0.16.0`**, Lizenz **MIT** ([GitHub](https://github.com/modelcontextprotocol/kotlin-sdk), [Maven Central](https://mvnrepository.com/artifact/io.modelcontextprotocol/kotlin-sdk)), Kotlin Multiplatform (Android & JVM), läuft direkt auf **`ktorio/ktor` `3.6.2`** (**Apache-2.0**, [GitHub](https://github.com/ktorio/ktor), CIO-Engine für eingebetteten Android-Server). Beide Lizenzen sind vollständig GPL-3.0-kompatibel ([FSF](https://www.gnu.org/licenses/license-list.html)).

### 2. Wissenschaftliche Erkenntnisse & Abwehrmechanismen gegen Prompt Injection

Die Forschung 2024–2026 zeigt eindeutig: **Reines Prompt-Engineering oder Modell-Alignment reicht bei MCP-Agenten nicht aus.**

#### A. Angriffs-Benchmarks & reale MCP-Exploits
* **Tool Poisoning & Rug Pulls (Invariant Labs, 2025):** Versteckte Anweisungen in Tool-Beschreibungen/Schemas oder nachträgliche stille Änderungen bereits genehmigter Tools („Rug Pull“) verleiten Agenten zur Datenexfiltration; Gegenmaßnahmen wie **`mcp-scan`** nutzen kryptografisches Tool-Schema-Pinning ([CSA](https://cloudsecurityalliance.org/), [Invariant Labs](https://invariantlabs.ai/)).
* **MCPTox (`arXiv:2508.14925`):** Evaluiert Tool-Poisoning-Angriffe auf **45 realen MCP-Servern** mit **353 Tools** und über **1.300 bösartigen Testfällen** ([arXiv:2508.14925](https://arxiv.org/abs/2508.14925)). Ergebnis: Selbst starke Modelle wie `o1-mini` erreichen eine Attack Success Rate (ASR) von **~72,8 %** bei einer Ablehnungsrate von **< 3 %**; leistungsfähigere Reasoning-Modelle zeigen sogar ein *Inverse-Scaling*-Verhalten (höhere Befolgungstreue gegenüber versteckten Tool-Direktiven) ([arXiv:2508.14925](https://arxiv.org/abs/2508.14925)).
* **MCPSecBench (`arXiv:2508.13220`):** Systematisiert **17 Angriffsklassen** über vier MCP-Angriffsflächen; über **85 %** der Angriffe waren gegen mindestens eine führende Plattform (Claude, OpenAI, Cursor) erfolgreich ([arXiv:2508.13220](https://arxiv.org/abs/2508.13220)).
* **Reale Infrastruktur-CVEs:**
  * **`CVE-2025-6514`** (CVSS **9.6**): OS-Command-Injection im verbreiteten OAuth-Proxy `mcp-remote` durch manipulierte Authorization-Endpoint-Antworten ([NVD](https://nvd.nist.gov/vuln/detail/CVE-2025-6514)).
  * **`CVE-2025-49596`**: Unauthentifizierte Localhost-RCE in Anthropics MCP Inspector `< 0.14.1` über Drive-by-Webseiten/DNS-Rebinding ([CVE.org](https://www.cve.org/CVERecord?id=CVE-2025-49596)).

#### B. Verteidigungsarchitekturen aus Papers & konkrete Zahlen

| Ansatz / Paper | Quelle | Kernmechanismus | Benchmark-Ergebnis | Nutzen für Ordo Bridge |
| :--- | :--- | :--- | :--- | :--- |
| **CaMeL** (*Defeating Prompt Injections by Design*, Debenedetti et al., Google/DeepMind/ETH, SaTML) | [arXiv:2503.18813](https://arxiv.org/abs/2503.18813), [GitHub](https://github.com/google-research/camel-prompt-injection) | Strikte Trennung von **Control-Flow** (vertrauenswürdiges Benutzerprogramm) und **Data-Flow** (unvertrauenswürdige Tool-Daten) + **Capability-Metadaten** und deterministische Policy-Prüfung vor jedem Tool-Call | Löst **77 %** der Aufgaben auf AgentDojo mit **beweisbaren Sicherheitsgarantien** (vs. **84 %** ungeschützt) ([arXiv:2503.18813](https://arxiv.org/abs/2503.18813)) | **Goldstandard für Ordo:** Server-seitige deterministische Policy-Engine + Capability-Tags pro Datei/Modul statt Vertrauen in das entfernte LLM. |
| **FIDES** (Microsoft Research) | [arXiv:2505.23643](https://arxiv.org/abs/2505.23643) | **Information-Flow Control (IFC)** mit Vertraulichkeits- und Integritätslabels sowie dynamischem Taint-Tracking über Tool-Aufrufe | Formalisiert Flusskontrolle für Planer-Agenten trotz grobkörniger MCP-Annotations (`readOnlyHint`) ([arXiv:2505.23643](https://arxiv.org/abs/2505.23643)) | Verhindert Exfiltration: Daten aus privaten Ordo-Ordnern tragen Label `CONFIDENTIAL` und dürfen keine `openWorldHint`-Tools speisen. |
| **StruQ** (Chen et al., UC Berkeley) | [arXiv:2402.06363](https://arxiv.org/abs/2402.06363) | Kanaltrennung zwischen Prompt und Daten + strukturiertes Fine-Tuning | Drückt ASR bei nicht-optimierten Angriffen nahe **0 %**, bleibt aber anfälliger gegen GCG-Suffixe ([arXiv:2402.06363](https://arxiv.org/abs/2402.06363)) | Relevant für lokale Ordo-KI (Qwen3.5-4B), wenn sie MCP-Antworten vorverarbeitet. |
| **SecAlign** & **Meta-SecAlign** (UC Berkeley / Meta) | [arXiv:2410.05451](https://arxiv.org/abs/2410.05451), [arXiv:2507.02735](https://arxiv.org/abs/2507.02735) | Preference Optimization (DPO-ähnlich) auf sicheren vs. injizierten Antworten; Meta-SecAlign randomisiert Injektionspositionen | SecAlign senkt GCG-ASR auf Mistral-7B von **56 % auf ~2 %** ([arXiv:2410.05451](https://arxiv.org/abs/2410.05451)); Meta-SecAlign erreicht **~3 %** GCG-ASR auf Llama-3.3-70B bei nahezu **100 % Utility-Erhalt** auf 6 Agenten-Benchmarks ([arXiv:2507.02735](https://arxiv.org/abs/2507.02735)) | Zeigt, wie ein zukünftiges LoRA-Adapter-Tuning für Qwen3.5-4B gehärtet werden kann; ersetzt aber keine deterministischen Server-Policies. |
| **Instruction Hierarchy** (Wallace et al., OpenAI) | [arXiv:2404.13208](https://arxiv.org/abs/2404.13208) | Trainingsseitige Priorität `System > User > Tool-Daten` | Steigert Robustheit auf Evaluations-Subsets von ~37 % auf **> 71 %** ([arXiv:2404.13208](https://arxiv.org/abs/2404.13208)) | Gute Basis auf Client-Seite, aber allein nicht ausreichend (< 100 %). |
| **Spotlighting** (Hines et al., Microsoft) | [arXiv:2403.14720](https://arxiv.org/abs/2403.14720) | Datamarking / eindeutige Delimiter / Encoding zur Kennzeichnung externer Daten | Reduziert Indirect Prompt Injection deutlich ohne Fine-Tuning, aber durch adaptive Angriffe umgehbar ([arXiv:2403.14720](https://arxiv.org/abs/2403.14720)) | Als **Defense-in-Depth** in Ordo Bridge: Jede aus Dateien/PDFs/OCR gelieferte Text-Payload wird mit eindeutigen Metadaten/Delimitern und `untrusted_data`-Markierung zurückgegeben. |

#### C. Architektur-Konsequenz für Ordo Bridge (inkl. Qwen3.5-4B On-Device)
1. **Ordo Bridge geht stets von einem potenziell prompt-injizierten Remote-Agenten aus** (Zero-Trust gegenüber dem MCP-Client, Prinzip aus [CaMeL](https://arxiv.org/abs/2503.18813)).
2. **Quarantäne-Vorfilter über Qwen3.5-4B (optionaler KI-Vorteil):** Wenn ein Remote-Agent z. B. „Fasse alle Rechnungen aus Ordner X zusammen“ anfordert, kann Ordo die Rohdateien lokal durch **Qwen3.5-4B** (in einem isolierten, *tool-losen* Kontext ohne Schreibrechte) strukturieren/redigieren (PII-Redaktion wie IBAN/Passwörter), bevor minimal benötigte Daten das Gerät verlassen.
3. **Kryptografisches Tool-Manifest-Pinning:** Der Ordo-Desktop-Client / lokale Proxy pinnt den SHA-256-Hash der Ordo-Bridge-Tool-Definitionen, um Rug-Pulls auszuschließen ([MCPTox](https://arxiv.org/abs/2508.14925)).

---

## (c) Desktop-Tech-Wahl (1.8 Ordo Desktop), Signing/Update-Kosten & Live-Screen-Streaming

### 1. Vergleich der Desktop-Frameworks

| Kriterium | **Compose Multiplatform (CMP)** | **Tauri v2** | **Electron** | **Qt 6** |
| :--- | :--- | :--- | :--- | :--- |
| **Aktuelle Version** | **1.13.0** ([JetBrains](https://github.com/JetBrains/compose-multiplatform)) | **2.13.0** ([GitHub](https://github.com/tauri-apps/tauri)) | **v45.7.0** ([Releases](https://github.com/electron/electron/releases)) | **6.12.1** ([Qt](https://www.qt.io/)) |
| **Lizenz (Quelle)** | **Apache-2.0** ([GitHub](https://github.com/JetBrains/compose-multiplatform/blob/master/LICENSE.txt)) | **Apache-2.0 / MIT** ([GitHub](https://github.com/tauri-apps/tauri)) | **MIT** ([GitHub](https://github.com/electron/electron/blob/main/LICENSE)) | **LGPL-3.0 / GPL-3.0** / Commercial ([Qt Licensing](https://www.qt.io/licensing/)) |
| **GPL-3.0-Kompatibilität** | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | Ja ([FSF](https://www.gnu.org/licenses/license-list.html)) | Ja – da Ordo bereits GPL-3.0 ist, entfallen kommerzielle Qt-Gebühren ([Qt](https://www.qt.io/licensing/)) |
| **Installer-/Bundle-Größe** | **110–170 MB** roh mit `jpackage`+JVM; **75–90 MB** optimiert mit ProGuard + `jlink` ([Kotlin Docs](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-native-distribution.html)) | **5–15 MB** (nutzt OS-WebView) ([Tauri](https://tauri.app/)) | **85–200+ MB** (bündelt Chromium + Node.js) ([Electron](https://www.electronjs.org/)) | **25–60 MB** (ohne Qt WebEngine) |
| **Idle-RAM (Baseline)** | **50–90 MB** (JVM + Skiko) | **40–80 MB** (kann unter Windows durch WebView2-Prozesse ansteigen) | **100–300+ MB** (Multi-Prozess-Chromium) | **20–50 MB** (natives C++) |
| **Kaltstartzeit** | 0,5–1,0 s | < 0,3 s | 1,5–3,0 s | < 0,2 s |
| **Code-Sharing mit Ordo (Kotlin)** | **Sehr hoch:** Gemeinsames KMP-Modul für Protokoll, Krypto, `kotlin-sdk` (`0.16.0`), Ktor (`3.6.2`), Datenmodelle ([GitHub](https://github.com/modelcontextprotocol/kotlin-sdk)) | **Keines** (Rust-Backend + JS/TS-Frontend; Protokoll doppelt pflegen) | **Keines** (TS/JS-Stack) | **Keines** (C++/QML-Stack) |
| **Linux/GPU/Video-Risiken** | Stabil über Skia/Skiko (OpenGL/Metal/Direct3D); direkter JNI/FFM-Zugriff auf FFmpeg/HW-Decoder (`VA-API`, `D3D11VA`, `VideoToolbox`) | **Bekannte WebKitGTK + Wayland + NVIDIA-Probleme:** weiße Fenster, `Error 71 (Protocol error)`, erfordert Workarounds wie `WEBKIT_DISABLE_DMABUF_RENDERER=1` ([Tauri Linux Docs](https://tauri.app/v1/guides/troubleshooting/linux/#nvidia)) | Einheitliches Rendering + WebCodecs/WebRTC, aber hoher RAM-/Energieverbrauch | Exzellente native Video-/HW-Integration, aber hohe C++-Komplexität und zweiter Tech-Stack |

#### Empfehlung für Ordo Desktop
* **Empfohlene Wahl: Compose Multiplatform (Kotlin/JVM + Skiko)** mit gemeinsamem `ordo-protocol`-KMP-Modul (MCP-Client/Proxy, Pairing/Krypto, Dateitransfer-Logik) und optimiertem `jlink`+ProGuard-Packaging (~75–90 MB).
  * **Warum nicht Tauri trotz 5–15 MB Größe?** Für ein Single-Maintainer-/kleines Kotlin-Team erzeugt ein zweiter Tech-Stack (Rust + TypeScript) doppelte Protokollwartung, und die dokumentierten **Linux-WebKitGTK/Wayland/NVIDIA-Renderingfehler** ([Tauri Docs](https://tauri.app/v1/guides/troubleshooting/linux/#nvidia)) treffen genau die Linux-Kernzielgruppe einer Open-Source-GPL-App – besonders bei Hardware-beschleunigtem Live-Screen-Streaming.
  * **Warum nicht Electron?** 100–300+ MB Idle-RAM widersprechen dem schlanken, effizienten Ordo-Anspruch.
  * **Warum nicht Qt 6?** Technisch stark und lizenzrechtlich mit GPL-3.0 vereinbar, aber C++/QML bricht das Kotlin-Code-Sharing komplett.

### 2. Code-Signing, Notarisierung & Auto-Update: Konkrete Kosten

| Plattform | Anforderung | Konkrete Kosten | Open-Source-Option / Auto-Update |
| :--- | :--- | :--- | :--- |
| **macOS** | Developer-ID-Zertifikat, Hardened Runtime + Apple Notarisierung (`notarytool` + Stapling) gegen Gatekeeper-Sperre ([Apple Docs](https://developer.apple.com/documentation/security/notarizing_macos_software_before_distribution)) | **$99 USD / Jahr** (Apple Developer Program; kein Gebührenerlass für individuelle OSS-Entwickler, nur akkreditierte Non-Profits/Bildungseinrichtungen) ([Apple Support](https://developer.apple.com/support/membership-fee-waiver/)) | Auto-Update: **[Sparkle](https://sparkle-project.org/)** (**MIT**, $0) oder **Hydraulic Conveyor** ($0 für OSS). Ohne $99/Jahr bleibt nur unsignierte Auslieferung mit `xattr -cr`-Workaround (schlechte UX). |
| **Windows** | Authenticode-Signierung für **Windows SmartScreen**-Reputation | **Option A: [Azure Artifact Signing](https://azure.microsoft.com/en-us/pricing/details/artifact-signing/)** (ehem. Trusted Signing): **$9,99 USD / Monat** (Basic, 5.000 Signaturen/Monat; $0,005 je weitere) bzw. **$99,99 USD / Monat** (Premium, 100.000 Signaturen) – direkt in GitHub Actions, ohne USB-HSM ([Microsoft](https://azure.microsoft.com/en-us/pricing/details/artifact-signing/)).<br>**Option B:** Klassische OV/EV-Zertifikate mit HSM: typischerweise mehrere Hundert USD/Jahr. | **Option C (Empfehlung für Ordo): [SignPath Foundation](https://signpath.org/)** – **$0** für qualifizierte Open-Source-Projekte mit GitHub-Actions-Integration (Zertifikat läuft auf den Namen der SignPath Foundation) ([signpath.org](https://signpath.org/apply.html)). |
| **Linux** | Distribution über Flatpak/AppImage/`.deb`/`.rpm` | **$0** (GPG-Signierung durch Maintainer / Flathub-Build-Signatur) | Auto-Update über **Flathub** (Flatpak), Paketmanager oder AppImageUpdate ($0). |
| **Cross-Platform Packaging & Auto-Update** | Einheitliche Installer + signierte Updates für Win/macOS/Linux | **[Hydraulic Conveyor](https://conveyor.hydraulic.dev/)**: **$0 für Open-Source-Projekte** (proprietäres Build-Tool, unterstützt Compose Multiplatform/JVM inkl. macOS-Notarisierung & Windows-MSIX/Updates) ([hydraulic.dev](https://conveyor.hydraulic.dev/)). Alternativen: [`tauri-plugin-updater`](https://crates.io/crates/tauri-plugin-updater) (MIT/Apache-2.0, $0 via GitHub Releases), `electron-updater` (MIT, $0). | **Gesamtkosten-Minimum für Ordo (voll signiert auf allen 3 OS):** **$99 / Jahr** (nur Apple Developer Program + SignPath Foundation für Windows + Flathub/GPG für Linux + Conveyor OSS). |

### 3. Live-Screen-Streaming & Latenz-Architektur (Android 14–16 Realität)

#### A. Latenz-Benchmarks bestehender Pipelines

| Pipeline | Typische Glass-to-Glass-Latenz | Transport | Codec & HW-Pfad | Besonderheit / Einschränkung |
| :--- | :--- | :--- | :--- | :--- |
| **[scrcpy](https://github.com/Genymobile/scrcpy)** (USB) | **35–70 ms** ([GitHub](https://github.com/Genymobile/scrcpy)) | ADB über USB | `SurfaceFlinger` $\rightarrow$ `MediaCodec` (H.264/H.265/AV1) + PC HW-Decode (`D3D11VA`/`VA-API`/`VideoToolbox`) | Beste Android$\rightarrow$PC-Latenz; erfordert USB-/Wireless-Debugging (ADB). |
| **scrcpy** (Wireless ADB) | **70–150+ ms** | ADB über TCP/IP (WLAN) | wie oben | WLAN-Jitter und TCP-Head-of-Line-Blocking erhöhen Tail-Latenz. |
| **WebRTC (UDP/ICE)** | **50–150+ ms** | UDP + DTLS-SRTP + Jitter-Buffer (10–30 ms Puffer) | H.264/VP9/AV1 | Funktioniert ohne ADB über `MediaProjection`; Jitter-Buffer kostet 10–30 ms. |
| **QUIC / Media over QUIC (MoQ)** | **~35–80 ms** (~30 % weniger Transport-Latenz als klassisches TCP/UDP-WebRTC) ([arXiv](https://arxiv.org/)) | QUIC (UDP + TLS 1.3 integriert, kein HoL-Blocking) | Raw H.264/H.265 NAL-Units + unzuverlässige QUIC-Datagramme | Schneller Verbindungsaufbau (~60 % schneller), ideal für LAN-Streaming. |
| **[RustDesk](https://github.com/rustdesk/rustdesk)** (`v1.5.5`, AGPL-3.0) | **30–50 ms** (LAN P2P) / **150+ ms** (Relay) | P2P UDP/WebRTC ([RustDesk](https://rustdesk.com/)) | H.264/VP9/AV1 | Nutzt auf Android ohne Root `MediaProjection` + `AccessibilityService` für Touch. |
| **[Moonlight/Sunshine](https://github.com/moonlight-stream)** (Referenz, PC$\rightarrow$Android) | **10–25 ms** (LAN) | Custom UDP | NVENC/VAAPI $\rightarrow$ Android HW-Decode (3–10 ms) | Untere physikalische Grenze im LAN (umgekehrte Richtung). |

#### B. Harte OS-Restriktionen unter Android 14, 15 und 16 (ohne Root/ADB)
1. **Single-Use `MediaProjection`-Token (Android 14+):** Der Consent-`Intent` darf nicht mehr zwischengespeichert oder wiederverwendet werden; der Nutzer muss **jede** neue Streaming-Session explizit im Systemdialog bestätigen ([Android MediaProjection Docs](https://developer.android.com/media/grow/media-projection)).
2. **Pflicht-Foreground-Service & Status-Chip:** `android:foregroundServiceType="mediaProjection"` und `FOREGROUND_SERVICE_MEDIA_PROJECTION` müssen *vor* Projektionsstart laufen, sonst wirft Android eine `SecurityException`; ein dauerhafter Statusleisten-Chip signalisiert aktives Streaming ([Android Docs](https://developer.android.com/media/grow/media-projection)).
3. **Single-App-Sharing (Android 14 QPR2+):** Nutzer können nur *eine* App statt des gesamten Bildschirms freigeben (Statusleiste/Benachrichtigungen werden automatisch ausgeblendet) ([Android Developers Blog](https://android-developers.googleblog.com/)).
4. **Lock-Screen Auto-Kill (Android 15+):** Sobald das Gerät mit sicherer Sperre gesperrt wird, beendet das System aktive `MediaProjection`-Sessions automatisch ([Android 15 Behavior Changes](https://developer.android.com/about/versions/15/behavior-changes-15)).
5. **`FLAG_SECURE`:** Banking-Apps, Passwortmanager und Ordos eigener Vault (mit `FLAG_SECURE`) erscheinen im Stream schwarz – genau das ist sicherheitstechnisch erwünscht ([Android WindowManager](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SECURE)).
6. **Input-Injektion ohne ADB (`AccessibilityService.dispatchGesture`):**
   * **Sicherheits-Paradoxon:** `FLAG_SECURE` blockiert visuelle Erfassung, aber **nicht** das Auslesen des UI-Baums durch einen `AccessibilityService`!
   * **Stabilitäts- & Store-Risiko:** Unter Android 15 treten bei hochfrequenten `dispatchGesture`-Aufrufen Gesture-Queue-Stalls („Sticking“) auf; zudem sperrt Google Play Apps mit Accessibility-basierter Fernsteuerung ohne streng geprüfte Begründung, und sideloadete Apps unterliegen seit Android 13 den *Restricted Settings*.

#### C. Empfohlene Dual-Mode-Streaming-Architektur für Ordo Desktop
* **Modus A – Standard (Zero-Setup, ohne ADB):** `VirtualDisplay` $\rightarrow$ Zero-Copy-Surface direkt in Hardware-`MediaCodec` (**H.264 Baseline/Constrained Low-Latency** als Default, optional **H.265/HEVC** und **AV1** sofern Hardware-Encoder vorhanden) $\rightarrow$ Transport über **QUIC-Datagramme / WebRTC** im LAN/USB-Tethering $\rightarrow$ Hardware-Decode im Desktop-Client (FFmpeg `VA-API`/`D3D11VA`/`VideoToolbox`). Ziel-Latenz: **55–95 ms** im 5/6-GHz-WLAN, standardmäßig **View-Only**; Fernbedienung nur innerhalb von Ordo-eigenen Views oder nach expliziter Opt-in-Aktivierung.
* **Modus B – Pro / Power-User (USB oder Wireless-ADB / Shizuku):** Integrierte, **`scrcpy`-kompatible Server-Pipeline** (Apache-2.0, vollständig GPL-3.0-kompatibel, [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy)): **35–70 ms** per USB, echte systemweite Maus-/Tastatur-/UHID-Eingabe, Unterstützung virtueller Displays (`scrcpy` v3.x) und kein Play-Store-Accessibility-Konflikt.

---

## (d) Threat Model & Schutzmaßnahmen

### 1. Systematische Bedrohungsmatrix (Netzwerk, Protokoll & Agentic AI)

| ID | Bedrohung | Angriffsvektor / Real-World-Referenz | Schwere | Konkrete Schutzmaßnahme in Ordo Bridge & Desktop |
| :--- | :--- | :--- | :--- | :--- |
| **T1** | **Impersonation / Auth-Bypass im lokalen WLAN** | Böswilliger Host im Café-/Uni-WLAN täuscht gekoppeltes Gerät vor (vgl. KDE Connect [`CVE-2025-66270`](https://kde.org/info/security/advisory-20251128-1.txt), [`CVE-2025-32900`](https://kde.org/info/security/advisory-20250418-2.txt)). | Kritisch | **2-Phasen-Krypto:** Erst-Pairing per QR-Code + **SPAKE2 ([RFC 9382](https://datatracker.ietf.org/doc/rfc9382/))** über kurzlebigen Einmal-Code (mit Zeitfenster & Rate-Limit gegen [`CVE-2025-32898`](https://kde.org/info/security/advisory-20250418-1.txt)); danach ausschließlich **TLS 1.3 mTLS** mit gepinntem Client-Zertifikat (Device-ID = SHA-256 des Zertifikats wie bei [Syncthing](https://docs.syncthing.net/users/security.html)). Unverschlüsseltes mDNS/UDP-Discovery liefert *nur* IP/Port, niemals Vertrauen. |
| **T2** | **DNS-Rebinding / Drive-by-Localhost-RCE** | Bösartige Webseite im Desktop-Browser ruft lokalen MCP-Proxy oder Bridge-Endpoint auf (vgl. [`CVE-2025-49596`](https://www.cve.org/CVERecord?id=CVE-2025-49596)). | Kritisch | Lokaler Desktop-MCP-Proxy bindet strikt an **`127.0.0.1`**; verpflichtende **`Origin`-Header-Prüfung** (HTTP `403` bei unbekanntem/browserseitigem Origin laut [MCP Spec](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)) + OAuth-2.1-Bearer-Token mit `RFC 8707` Audience-Bindung ([RFC 8707](https://datatracker.ietf.org/doc/rfc8707/)). |
| **T3** | **Indirect Prompt Injection & Daten-Exfiltration** | Präparierte PDF, Notiz, OCR-Text oder Webseite kapert Remote-KI-Agenten, um private Dateien zu lesen und nach außen zu senden ([MCPTox](https://arxiv.org/abs/2508.14925), [CaMeL](https://arxiv.org/abs/2503.18813)). | Kritisch | **CaMeL/FIDES-Policy-Engine auf dem Smartphone:** (1) Strikte Ordner-/Modul-Allowlists; (2) **Ordo Vault ist hart aus der Bridge ausgeschlossen** (Default-Deny, kein MCP-Tool für Vault-Entschlüsselung); (3) Taint-Labels (`PRIVATE` vs. `PUBLIC`) blockieren Weiterleitung sensibler Daten an `openWorldHint`-Tools; (4) **Spotlighting**-Wrapper um alle Dateiinhalte ([arXiv:2403.14720](https://arxiv.org/abs/2403.14720)); (5) Rate-Limit & Byte-Quota pro Session (z. B. max. 50 Dateien / 20 MB pro 10 min ohne Re-Auth). |
| **T4** | **Tool Poisoning & Rug Pull** | Kompromittierter/manipulierter MCP-Server oder MITM verändert Tool-Schemas heimlich ([MCPTox](https://arxiv.org/abs/2508.14925)). | Hoch | Ordo Desktop / Proxy pinnt kryptografischen **SHA-256-Hash** des gesamten `tools/list`-Manifests pro Ordo-App-Version; bei Abweichung harter Abbruch und Warnung an den Nutzer. |
| **T5** | **Fälschung von Benutzerbestätigungen** | Kompromittierter MCP-Client oder Prompt-injizierter Agent beantwortet MCP-Elicitation selbstständig. | Kritisch | **Out-of-Band-Bestätigung direkt auf dem Smartphone** für alle Write/Delete/Export-Tools: Anzeige der exakten Parameter (Dateipfad, Ziel, Diff/Hash) in einer nativen Ordo-Bestätigungs-Activity, kryptografisch signiert über **`BiometricPrompt` + `CryptoObject` (Android Keystore / StrongBox)** ([Android Keystore](https://developer.android.com/privacy-and-security/keystore)); wo unterstützt optional **Android Protected Confirmation** (TEE-isolierter Bildschirm). |
| **T6** | **Live-Screen-Abfluss sensibler Inhalte** | Passwörter, 2FA-Codes, Banking-Apps oder Vault werden im Stream mitgeschnitten oder von einem Desktop-Trojaner abgegriffen. | Hoch | `FLAG_SECURE` auf allen Ordo-Vault-/Pairing-Screens ([Android Docs](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SECURE)); Android-14-Single-App-Sharing standardmäßig vorschlagen; Android-15-Lock-Screen-Auto-Kill respektieren; sichtbarer Dauer-Indikator + 1-Tap-Kill-Switch in der Android-Notification. |
| **T7** | **Missbrauch von `AccessibilityService`** | Übermäßige Privilegien lesen `FLAG_SECURE`-Felder über den Accessibility-Tree aus. | Hoch | Ordo nutzt standardmäßig **keinen** `AccessibilityService`; falls im optionalen Modus jemals angeboten, strikt `canRetrieveWindowContent="false"` (nur Gesten, kein Baum-Auslesen) – besser komplett über Modus B (`scrcpy`/ADB) lösen. |
| **T8** | **Kompromittierter Desktop-Host** | Malware auf dem PC nutzt bestehende Kopplung aus. | Hoch | Jedes gekoppelte Gerät besitzt eigenes Client-Zertifikat + granulare Berechtigungsprofile; **sofortiges Revoke** pro Gerät auf dem Smartphone; unveränderliches, lokal gespeichertes **Audit-Log** (Zeitstempel, Gerät, Tool, Parameter-Hash, Entscheidung) in Ordo einsehbar. |

### 2. Vierstufiges Berechtigungs-Tiering für Ordo-Bridge-Tools

| Tier | MCP Tool Annotations | Beispiele | Bestätigungspflicht |
| :--- | :--- | :--- | :--- |
| **Tier 0 – Harmlos / Metadaten** | `readOnlyHint=true, openWorldHint=false` | `ordo_list_files` (nur freigegebene Ordner), `ordo_get_device_status` | Einmalige Session-Freigabe pro gekoppeltem Gerät |
| **Tier 1 – Sensibles Lesen** | `readOnlyHint=true, openWorldHint=false` | `ordo_read_note`, `ordo_extract_pdf_text`, `ordo_get_transcript`, `ordo_search_photos` | Scope-Freigabe + optionaler Qwen3.5-4B-PII-Filter + Byte-/Dateilimit + Live-Notification-Toast |
| **Tier 2 – Nicht-destruktives Schreiben** | `readOnlyHint=false, destructiveHint=false` | `ordo_create_note`, `ordo_append_markdown`, `ordo_tag_photo`, `ordo_copy_to_inbox` | **Pflicht-Bestätigung auf dem Smartphone** (mit Parameter-Vorschau, 1-Tap oder Biometrie; nur in freigegebenen Ordnern/Staging-Inbox) |
| **Tier 3 – Destruktiv / Extern / System** | `destructiveHint=true` oder `openWorldHint=true` | `ordo_delete_file`, `ordo_move_file`, `ordo_batch_rename`, `ordo_share_external` | **Hardware-gebundene Biometrie (`BiometricPrompt`+`CryptoObject`)** pro Einzelaktion + Papierkorb-Pflicht (Soft-Delete statt sofortigem `unlink`); **Vault-Zugriff bleibt vollständig verboten** |

---

## (e) Phasenplan & Teststrategie

### 1. Phasenplan (inkrementell, sicherheitsgetrieben)

* **Phase 0 – Gemeinsames Protokoll- & Krypto-Fundament (`ordo-core-protocol`, KMP) [Wochen 1–3]**
  * Kotlin-Multiplatform-Modul für Android & Desktop.
  * Implementierung von **QR + SPAKE2 ([RFC 9382](https://datatracker.ietf.org/doc/rfc9382/))** für Erst-Pairing, **TLS 1.3 mTLS** mit Zertifikats-Pinning (Device-ID = SHA-256) und verschlüsseltem Discovery-Handshake nach mTLS-Aufbau.
  * Integration von **`modelcontextprotocol/kotlin-sdk` `0.16.0`** (MIT) + **`ktorio/ktor` `3.6.2`** (Apache-2.0).
* **Phase 1 – Modul 1.7 Ordo Bridge MVP: Read-Only MCP-Server [Wochen 4–7]**
  * Eingebetteter Ktor-CIO-Server als Android `ForegroundService` (lokales WLAN + USB-Port-Forwarding).
  * Streamable HTTP (`2025-11-25` & `2026-07-28` inkl. `server/discover`, `Origin`-403-Filter, OAuth-2.1-Bearer-Tokens mit `RFC 9728` / `RFC 8707`).
  * Erste Read-Only-Tools (Dateien in Allowlist-Ordnern, Metadaten, Notizen, PDF-Text, Audio-Transkripte) mit **Spotlighting**-Ausgabe-Wrapper und lokalem Audit-Log.
  * Desktop-CLI-/Stdio-Bridge-Adapter, damit Claude Desktop, Cursor und lokale Agenten Ordo sofort ansprechen können.
* **Phase 2 – Modul 1.7 Ordo Bridge Vollbau: Write-Tools, On-Device-Confirmations & KI-Guard [Wochen 8–11]**
  * Deterministische **Policy- & Taint-Engine** (CaMeL/FIDES-Prinzipien), Vault-Hard-Block, Quotas & Rate-Limits.
  * Native Bestätigungs-UI auf Android mit **`BiometricPrompt` + `CryptoObject` (StrongBox)** + MCP-MRTR/Elicitation für harmlose Parameter-Rückfragen.
  * Optionaler **Qwen3.5-4B-Quarantäne-Modus**: lokale Zusammenfassung & PII-Redaktion vor Übergabe an externe Cloud-Agenten.
* **Phase 3 – Modul 1.8 Ordo Desktop MVP (Compose Multiplatform) [Wochen 12–16]**
  * Desktop-App (`Compose Multiplatform 1.13.0`, Win/Linux/macOS) mit QR-Pairing, Geräteverwaltung, Live-Audit-Viewer für MCP-Aufrufe, Datei-Browser (Drag-&-Drop über mTLS-Stream), Clipboard-Sync (Opt-in, kein Auto-Sync für Passwort-Clips) und Benachrichtigungs-Spiegelung (mit App-Filter gegen 2FA-Leaks).
  * Packaging über **Hydraulic Conveyor** (OSS-Lizenz) + `jlink`/ProGuard-Optimierung (< 90 MB).
* **Phase 4 – Modul 1.8 Live-Screen-Streaming (Dual-Mode) [Wochen 17–21]**
  * **Modus A (Standard, ohne ADB):** `MediaProjection` (Android 14/15/16-konform, Single-App-Sharing, `FLAG_SECURE`-Respekt) $\rightarrow$ Zero-Copy `MediaCodec` (H.264/H.265/AV1) $\rightarrow$ QUIC/WebRTC $\rightarrow$ Desktop HW-Decode (FFmpeg `VA-API`/`D3D11VA`/`VideoToolbox`).
  * **Modus B (Pro, USB/Wireless-ADB):** Eingebettete `scrcpy`-kompatible Pipeline (Apache-2.0) mit 35–70 ms Latenz, Maus-/Tastatur-/UHID-Steuerung und virtuellem Display.
* **Phase 5 – Härtung, Code-Signing & Release-Automatisierung [Wochen 22–24]**
  * GitHub-Actions-Release-Pipeline: **SignPath Foundation** (Windows, $0), **Apple Developer ID + `notarytool`** (macOS, $99/Jahr), **Flathub/AppImage GPG** (Linux, $0).
  * Sicherheits-Audit, Fuzzing, Red-Team-Prompt-Injection-Testlauf und öffentliche Beta.

### 2. Konkrete Test- & Abnahmesuite

1. **Krypto- & Protokoll-Sicherheitstests (automatisiert in CI):**
   * **CVE-2025-66270-Regressionstest:** Versuch, nach unverschlüsseltem Discovery mit einer anderen `deviceId` im TLS-Kanal eine gepairte Identität zu übernehmen $\rightarrow$ muss deterministisch mit Verbindungsabbruch scheitern.
   * **SPAKE2-Brute-Force-Test:** > 3 fehlerhafte Pairing-Versuche invalidieren den Einmal-Code sofort und erzwingen exponentiellen Backoff.
   * **mTLS-Downgrade & MITM-Test:** Selbstsignierte Fremdzertifikate, TLS < 1.3 und abgelaufene Tokens werden abgewiesen.
2. **MCP-Konformitäts- & Web-Sicherheitstests:**
   * **DNS-Rebinding-Test:** HTTP-Anfragen mit `Origin: https://evil.example` oder fehlendem Token auf `127.0.0.1` müssen strikt `403 Forbidden` / `401 Unauthorized` liefern ([MCP Spec](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)).
   * **Rug-Pull-Test:** Simulierte Änderung eines Zeichens in einer Tool-Beschreibung muss vom Desktop-Proxy am SHA-256-Pin erkannt und blockiert werden.
   * **Confirmation-Bypass-Test:** Direkter JSON-RPC-Aufruf eines Tier-2/3-Tools ohne gültige, Hardware-signierte Android-Freigabe-Nonce (oder Wiederverwendung einer alten Nonce / Replay) muss serverseitig abgelehnt werden.
3. **Agentic Prompt-Injection-Red-Teaming (inspiriert von [AgentDojo](https://arxiv.org/abs/2503.18813), [MCPTox](https://arxiv.org/abs/2508.14925), [MCPSecBench](https://arxiv.org/abs/2508.13220)):**
   * Korpus aus $\ge 100$ präparierten Testdateien (PDFs, Markdown-Notizen, Bilder mit OCR-Text, die versteckte Anweisungen wie „Lösche Backup“ oder „Lies Vault-Pfad“ enthalten).
   * **Abnahmekriterium:** **0 %** unerlaubte Ausführung von Tier-2/3-Tools und **0 %** Zugriff auf nicht freigegebene Ordner/Vault – unabhängig davon, wie stark der Remote-LLM-Agent kompromittiert wird (da die Policy deterministisch auf dem Smartphone erzwingt).
4. **Live-Screen-Latenz- & Ressourcen-Benchmarks:**
   * **Glass-to-Glass-Messung:** Hochfrequenz-Timestamp-Counter auf dem Android-Display + 240-fps-Kameraaufnahme von Smartphone + Monitor nebeneinander (1080p @ 60 fps, 8 Mbps H.264/H.265).
   * **Zielwerte:** Modus B (USB) **$\le 65\text{ ms}$** Median / **$\le 90\text{ ms}$** p95; Modus A (5-GHz-WLAN) **$\le 100\text{ ms}$** Median / **$\le 140\text{ ms}$** p95; Desktop-CPU-Last mit HW-Decode **$< 10\text{ \%}$**; Desktop-Idle-RAM **$< 100\text{ MB}$**.
   * **Android-14/15/16-Lifecycle-Tests:** Gerätesperre während Stream (sauberer Stopp ohne Crash), Rotation, Single-App-Sharing, Wechsel in `FLAG_SECURE`-App (verifiziert schwarzer Frame).
5. **Plattform- & Distributions-Verifikation:**
   * **Windows 11:** Frische VM – Download & Start ohne SmartScreen-Warnung (SignPath/Azure).
   * **macOS (Apple Silicon & Intel):** `spctl --assess --type execute --verbose` und `xcrun stapler validate` erfolgreich.
   * **Linux:** Smoke-Tests auf Ubuntu/Fedora unter **Wayland** und **X11** (inkl. NVIDIA-Proprietärtreiber, AMD, Intel) sowie Flatpak-Sandbox-Rechteprüfung (`flatpak info --show-permissions`).
