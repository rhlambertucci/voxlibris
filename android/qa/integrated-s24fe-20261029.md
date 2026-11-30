# #46 — validação integrada no S24 FE, 29/10/2026

## Estado

**Consolidado final (Critérios 1–9 validados).** Critérios 1 (com TalkBack
real na #47 para versão futura), 2, 4, 5, 6, 7, 8 e 9 aprovados; Critério 3
parcial com ressalva não bloqueante no imediato `1,0×` (pausas curtas entre
parágrafos). Correção da tolerância a `Content-Type` vazio em `HTTP 200` no
SIWC integrada na `master` pelo PR #82 (`5fbd5a7`). Referências: #46, spec #24
e decisões posteriores da #12. TalkBack real continua registrado na #47 para
versão futura, conforme decisão da #46.

## Linha de base

- Checkout: master limpa, commit `31f1372f57d9424c45cc7868e3861e23c54fb2d4`.
  Registro isolado em `VoxLibris-issue-46`, branch `test/46-validacao-integrada`.
- Aparelho consultado nesta sessão: Samsung Galaxy S24 FE, `SM-S721B`,
  Android 16/API 36, build `BP4A.251205.006.S721BXXSEDZI1`.
- PackageManager: `br.com.voxlibris`, versão 0.1.1, versionCode 2, sem flag
  DEBUGGABLE; instalação inicial 28/10/2026 18:49:52; update 29/10/2026 10:48:52.
  APK/certificado não foram verificados novamente; isso não identifica o commit
  do binário instalado.
- Fonte do sistema 1.0. A flag global accessibility_enabled=1 não identifica
  o serviço ativo nem comprova TalkBack.
- `df -h /data`: 105 GB totais, 82 GB usados, 23 GB disponíveis, arredondados
  pelo comando; não é inventário do aplicativo.
- Bateria inicial 55%, temperatura 34,6 °C; nova amostra 55% e 34,7 °C.
  Alimentação USB e carregamento ativos: não é medição de consumo/autonomia.
- Coleta inicial encerrada em 29/10/2026 13:30:54, UTC−03:00.

## Execução observada

1. `am start -n br.com.voxlibris/.MainActivity` abriu a instalação existente.
2. Toques ADB e hierarquia UI Automator: Início → Acervo → Descobrir → Perfil
   → Início. As quatro abas apresentaram títulos e controles de navegação.
   Isso não comprova renderização, foco, ambos os temas ou acessibilidade.
3. Início informou ausência de leitura para retomar; Acervo mostrou zero livros.
   Perfil mostrou interesses, temas e referências não informados.
4. Descobrir apresentou contexto do pedido e o aviso de armazenamento local.
   Não foram acionados login, pedidos de IA ou busca bibliográfica.
5. PID observado 20044. Memória após navegação: PSS 114755 KB, RSS 182977 KB,
   swap PSS 22172 KB. Amostra pontual, não pico nem consumo de preparo.
6. `logcat -d --pid=20044 -t 300`, filtrado por FATAL EXCEPTION, AndroidRuntime,
   SQLiteException e ANR in, sem correspondências. O recorte limitado não
   demonstra ausência de falhas em toda a sessão.

Até esta coleta inicial: sem reinstalação, limpeza, remoção de recursos, cadastro, edição ou alteração de
permissões/rede/Bluetooth/acessibilidade. Sem testes JVM, lint ou instrumentação
nesta sessão. Nenhum aceite auditivo ou autorização online foi presumido.

## Pendências por critério da #46

1. Navegação integrada: resultado aprovado em bancada isolada (`br.com.voxlibris.qa46`),
   pendente TalkBack real na #47. Na instalação isolada `br.com.voxlibris.qa46`
   (`0.1.3` / `4`), foram confirmados validações de formulário com preservação de
   foco (`"Informe o título para salvar."` e `"Informe o nome da biblioteca para
   salvar."`), cadastro sem arquivo com capa sintética, criação/associação de
   biblioteca (`Colecao QA46`), avaliação, anexo posterior de PDF limpo em fluxo
   e persistência dos temas **Noturno** e **Papel** após `am force-stop`. TalkBack
   real continua pendente na #47, conforme decisão registrada na #46.
2. Leitura silenciosa EPUB/PDF offline: resultado aprovado em conjunto com a
   bancada isolada. No S24 FE em modo avião e com Wi-Fi desligado, o EPUB reabriu
   no capítulo I após `am force-stop`, preservando fonte e tema, e o PDF textual
   renderizou na página 13 de 199. Na versão 0.1.3 (4), foram confirmadas a
   alternância de leitura silenciosa para acompanhada preservando o ponto em EPUB
   (`CAPÍTULO XXIX – O imperador`) e, no pacote isolado `br.com.voxlibris.qa46`,
   a navegação por capítulos/notas (`corpus-1.epub` e `one-column.pdf`, com
   pausa na nota e retorno sem retomada automática), a alternância silenciosa →
   acompanhada na página 2 de 3 do PDF em fluxo, o cenário sem voz nem modelo
   instalado (leitura visual preservada em EPUB/PDF com bloqueio explícito de
   `Ouvir EPUB` e `Ouvir PDF`) e a troca cruzada entre EPUB e PDF em modo avião
   preservando o ponto de cada livro após `am force-stop`. Evidências: «Dados e
   leitura offline observados», «Atualização 0.1.3 (4) e próxima bateria física —
   29/11/2026» e «Bateria física (Alex/Santa e PDF em fluxo) e bancada isolada —
   29/11/2026».
3. Sincronização: resultado parcial (aceite auditivo obtido para Dora, Alex,
   Santa e PDF limpo em fluxo; mantida ressalva anterior do imediato 1,0×).
   Confirmados em 0.1.3 (4) no app pessoal (`br.com.voxlibris`) a retomada no
   primeiro toque após perda de foco (`244 ms`), o destaque com Dora real a 1,0×
   no `CAPÍTULO II`, destaque sobre nós inline (`<em>`) no `CAPÍTULO I`, o
   bloqueio/aviso de `Ouvir PDF` antes da página 1 em `Dom Casmurro - QA46 PDF` e
   a aprovação humana de **Alex**, **Santa** e **Dora**. No pacote isolado
   `br.com.voxlibris.qa46`, foram verificados destaque distinto em frases
   repetidas (`"A mesma frase."` 1.ª e 2.ª ocorrências), nós inline, pausa em
   nota, transição automática de capítulo (`Capítulo um` → `Capítulo dois`) em
   `corpus-1.epub`, fluxo limpo com repetição e transição automática de página
   (2 → 3) em `one-column.pdf`, e leitura contínua em fluxo extenso com
   aprovação humana (`clean-long-flow.pdf`, páginas 1 → 2). Evidências: «Dora real
   a 1,0× — destaque aprovado; fluidez com ressalva», «Correção e revalidação da
   retomada por Bluetooth — 29/11/2026», «Atualização 0.1.3 (4) e próxima bateria
   física — 29/11/2026» e «Bateria física (Alex/Santa e PDF em fluxo) e bancada
   isolada — 29/11/2026». Permanece registrada apenas a observação da rodada
   anterior sobre pausas curtas entre parágrafos no imediato `1,0×` (`CAPÍTULO
   III`).
4. Preparo integral: resultado aprovado em obra representativa menor fora do
   USB e em falta de espaço (com medição parcial de 42 segmentos em `Dom
   Casmurro`). Em `br.com.voxlibris` 0.1.3 (4), foi exercitado `Preparar áudio`
   → `Livro inteiro · Dora` sobre `Dom Casmurro - QA46 EPUB` (`67.675 palavras`
   / `380.134 caracteres`): progresso até 28 segmentos (43 s de áudio base) em
   47 s, cancelamento com liberação do motor (`TOTAL PSS` de `708.758 KB` para
   `544.593 KB`), `am force-stop` preservando os 28 segmentos (`TOTAL PSS:
   208.010 KB`) e retomada explícita avançando até 42 segmentos (1 min 8 s) em
   74 s (`TOTAL PSS: 692.610 KB`, `Native Heap: 507.108 KB`); também foram
   concluídos `CAPÍTULO III – A denúncia · Alex` (63 segmentos / 3 min 36 s /
   237 s) e `CAPÍTULO VIII – É tempo · Santa` (8 segmentos / 0 min 34 s / 41 s).
   No emulador isolado `VoxLibris_API_36` (`br.com.voxlibris.qa46`), foi validada
   a simulação de falta física de espaço durante inspeção de backup e preparo
   de áudio, com mensagens claras, preservação dos dados e segmentos
   confirmados, e retomada após liberação de espaço. No S24 FE desconectado do
   cabo USB (`br.com.voxlibris.qa46`), `ObraRepQA46` (`rep-book-qa46.epub`, 4
   capítulos) concluiu 100% de `Livro inteiro · Dora` (`Pronto · 76 segmentos
   confirmados · 9 min 26 s de áudio base`, `Tempo de preparo confirmado:
   682 s`), com queda real de bateria de `53%` (`1.261.125 µAh`) para `48%`
   (`1.149.500 µAh`), temperatura de `32,1 °C` para `37,3 °C` em 12 min 25 s
   sem carga USB, e memória final `TOTAL PSS: 265.870 KB` (`Native Heap:
   57.064 KB`). Evidências: «Atualização 0.1.3 (4) e próxima bateria física —
   29/11/2026», «Bateria física (Alex/Santa e PDF em fluxo) e bancada isolada —
   29/11/2026», «Falta física de espaço em emulador isolado — 29/11/2026» e
   «Preparo integral completo fora do USB (`ObraRepQA46`) — 29/11/2026».
5. Reprodução por 30 minutos: resultado aprovado em `0.1.3 (4)`. Dora preparada
   a 1,0× completou 30min02s com tela apagada, USB conectado e Não Perturbe em
   modo somente alarmes, verificado por amostras do Android. Em `0.1.3 (4)`
   (`br.com.voxlibris`, `Dom Casmurro - QA46 EPUB`, `Dora`, Bluetooth A2DP
   `xx:xx:xx:xx:b8:f6`), o responsável exercitou os controles pelo fone
   Bluetooth fora do USB entre `15:55` e `16:00`, registrando transições
   `PLAYING` / `PAUSED` na `MediaSession` (`128`), `AudioTrack` ativo em A2DP e
   `AvrcpTargetService` (`setA2dpAudioState`), com aprovação (`"Tudo funcionando
   bem."`). Em seguida, a escuta humana contínua de 30 minutos no carro e os
   controles físicos pelos botões do carro foram realizados e aprovados por
   ateste do responsável (sem captura ADB durante a condução), encerrando o
   Critério 5. Evidência: «Controles Bluetooth e áudio em segundo plano
   (Critério 5) — 29/11/2026».
6. Velocidades e latência: resultado aprovado na escuta humana para Dora, Alex e
   Santa (com uma amostra inicial acima da meta de 5 s para Alex descarregado).
   Em `br.com.voxlibris` 0.1.3 (4) (`Dom Casmurro - QA46 EPUB`), medidas as
   latências do toque ao pipeline (`AudioTrack setVolume` / `state:started`):
   - **Dora:** **571 ms (0,57 s)** no preparado (`CAPÍTULO II`, meta ≤ 1 s),
     **722 ms (0,72 s)** com motor carregado (`CAPÍTULO IV`, meta ≤ 3 s) e
     **2.791 ms (2,79 s)** com motor descarregado após `am force-stop`
     (`CAPÍTULO III`, meta ≤ 5 s).
   - **Alex:** **253 ms (0,25 s)** no preparado (`CAPÍTULO III`, meta ≤ 1 s),
     **1.168 ms (1,17 s)** com motor carregado (meta ≤ 3 s), **6.328 ms (6,33 s)**
     descarregado na 1.ª tentativa logo após preparo (acima de 5 s) e
     **2.739 ms (2,74 s)** descarregado na 2.ª tentativa após `am force-stop`
     (`CAPÍTULO X`, meta ≤ 5 s).
   - **Santa:** **323 ms (0,32 s)** no preparado (`CAPÍTULO VIII`, meta ≤ 1 s),
     **1.246 ms (1,25 s)** com motor carregado (meta ≤ 3 s) e **3.026 ms (3,03 s)**
     descarregado após `am force-stop` (meta ≤ 5 s).
   Na escuta em sequência supervisionada, o responsável aprovou **Dora**, **Alex**
   e **Santa** nas velocidades `0,9×` / `1,0×` (imediato) e `1,15×` / `1,5×` /
   `2,0×` (preparado). Evidências: «Atualização 0.1.3 (4) e próxima bateria
   física — 29/11/2026» e «Bateria física (Alex/Santa e PDF em fluxo) e bancada
   isolada — 29/11/2026».
7. Alex/Santa/Dora: aprovado pela escuta humana em 0.1.3 (4). **Dora**, **Alex**
   e **Santa** foram avaliadas e aprovadas pelo responsável em `0,9×` / `1,0×`
   (imediato) e `1,15×` / `1,5×` / `2,0×` (preparado), mantida apenas a ressalva
   da rodada anterior sobre pausas curtas entre parágrafos no imediato `1,0×` com
   Dora (`CAPÍTULO III`).
8. Integração online: resultado **aprovado em bancada isolada** (`br.com.voxlibris.qa46`).
   Validados no S24 FE: busca bibliográfica opcional na Open Library
   (`Dom Casmurro` / `Machado de Assis`, prévia `Revisar correspondência`,
   `Incorporar`, desligamento de sugestões e preservação de rascunho ao
   cancelar), ciclo completo do SIWC em `Perfil → Conexão para IA` (zero
   chamadas ao abrir, recusa no navegador, login real, rotação e reabertura
   após `am force-stop`, `Renovar acesso` sem envio e `Revogar acesso no
   provedor`), prévias exatas + autorização explícita em **Conversas** e
   **Descobrir** e ambas as gerações vivas pós-`a1337a9`:
   - **Descobrir:** `/v1/responses` retornou `HTTP 200` (`143.577 bytes` SSE),
     com `3 de 5 sugestões confirmadas por Open Library e Wikidata` (*Tudo é rio*,
     *Torto Arado*, *Um defeito de cor*), aprovação humana da utilidade das
     sugestões/justificativas/evidências (`"Tudo está funcionando muito bem
     agora..."`), bloqueio (`Não recomendar esta obra`) e desbloqueio
     (`Obras bloqueadas` → `Desbloquear obra`).
   - **Conversas:** `Análise 1` gerou `Interpretações pendentes` com opções de
     aceite/correção/recusa e preservação da prioridade do perfil declarado
     (`Interesses: Romance brasileiro`).
   - **Integração em `master`:** a tolerância a `Content-Type` vazio em `HTTP
     200` no `OpenAiProfileHttp` (`SiwcProfileProvider.kt`), validada no
     ensaio ao vivo em `br.com.voxlibris.qa46`, foi integrada na `master` pelo
     PR #82 (`5fbd5a7`). Evidências: «Integração online real (Critério 8) —
     29/11/2026» e «Retomada da integração online real (Critério 8) —
     29/11/2026».
9. Backup/restauração/atualização: resultado **aprovado** (fluxos de backup,
   restauração e atualização sobreposta com assinatura definitiva validados).
   O backup protegido foi exportado e inspecionado no app pessoal com dois
   livros, dois documentos disponíveis e zero ausentes. As atualizações
   sobrepostas de 0.1.1 (2) para 0.1.2 (3) e de 0.1.2 (3) para 0.1.3 (4), com o
   mesmo certificado de desenvolvimento, preservaram documentos, pontos, áudios
   preparados e preferências. Em bancada isolada (`br.com.voxlibris.qa46`),
   passaram 19/21 testes instrumentados (todos os casos de persistência de
   restauração, backup, armazenamento, bibliotecas e avaliações; as 2 falhas em
   `RestoreUiTest`/`BackupUiTest` ocorreram por incompatibilidade do Espresso
   `InputManager.getInstance` no Android 16) e os fluxos ao vivo na UI
   confirmaram exportação com e sem documentos, recusa de senha incorreta sem
   sobrescrita, cancelamento (`Manter dados atuais`), sinalização de documentos
   ausentes (`4 livro(s), 0 documento(s) disponíveis e 4 ausente(s)`) e
   restauração completa com os 4 documentos e tema `Noturno`. Na validação final
   em emulador Android 16 isolado (`VoxLibris_API_36`) com os APKs públicos
   definitivos (`voxlibris-0.1.4-vc5-release.apk` → `voxlibris-0.1.5-vc6-release.apk`,
   sem flag `DEBUGGABLE`, mesma assinatura), foram confirmados: criação de dados
   sintéticos (2 livros — 1 EPUB com ponto de leitura e 1 sem arquivo —,
   biblioteca `Biblioteca C9 Emu` e tema `Noturno`), exportação de backup com
   documentos (`3.607 bytes`), inspeção com cancelamento (`Manter dados atuais`),
   atualização sobreposta `0.1.4 (5)` → `0.1.5 (6)` preservando integralmente
   dados, documento e ponto após `am force-stop`, mutação pós-atualização (3.º
   livro + tema `Papel`) e restauração explícita (`Substituir todos os registros`)
   devolvendo fielmente `2 livro(s)`, `1 documento` e tema `Noturno`. Evidências:
   «Proteção dos dados e identidade», «Dados e leitura offline observados»,
   «Atualização 0.1.3 (4) e próxima bateria física — 29/11/2026», «Bateria física
   (Alex/Santa e PDF em fluxo) e bancada isolada — 29/11/2026» e «Atualização
   assinada definitiva e restauração em emulador Android 16 (Critério 9) —
   29/11/2026».
10. Evidências/aceite: consolidados para a #46; validados os critérios 1–9
    (com TalkBack real na #47 para versão futura; escuta de Alex, Santa, Dora e
    PDF limpo em fluxo aprovadas; critério 3 com ressalva não bloqueante sobre
    pausas curtas entre parágrafos no imediato `1,0×`), com a correção de
    `Content-Type` vazio no SIWC já integrada na `master` pelo PR #82
    (`5fbd5a7`).

## Próximo bloco

Selecionar com o leitor EPUB e PDF textual de teste e livro representativo para
preparo integral. Acervo observado vazio; não inferir disponibilidade de documentos
ou vozes a partir de sessões antigas. Começar por cadastro e leitura silenciosa.
Não remover recursos existentes nem esgotar disco pessoal para simular falhas.
Sem release, merge ou fechamento de issue/spec/mapa como consequência desta sessão.

## Segundo bloco — documentos fornecidos pelo leitor

Execução entre aproximadamente 13:37 e 13:52, UTC−03:00. O leitor indicou
`C:/Vibe_Coding/VoxLibris/Livros` como fonte dos documentos para o ensaio.

### Corpus e transferência

- EPUB: `dom_casmurro_assis.epub`, 643331 bytes, SHA-256
  `8b62a3766ca35d903e02c5ad67f9ac0f253f70c9ff885459df2c01621642b9ee`.
- PDF: `Dom Casmurro.pdf`, 2051179 bytes, SHA-256
  `639aa4bd21933aa86d31e4b1a62c1472933bb8e8cf2023f1d622eb0a2be12acc`.
- Cópias em `/sdcard/Download/VoxLibris-46/`, com o PDF renomeado para
  `dom_casmurro.pdf`. Hashes consultados no aparelho coincidiram com os originais.
  Nenhum original foi modificado ou excluído. O seletor inicialmente mostrou
  a pasta vazia; após MEDIA_SCANNER_SCAN_FILE, as duas cópias apareceram.

### Cadastro e leitura visual

1. Desligadas as sugestões bibliográficas no formulário antes de digitar.
   O segundo formulário manteve o controle desligado. Nenhuma busca online
   ou integração de IA foi acionada; não foi capturado tráfego de rede.
2. Criados pelo aplicativo dois cadastros sem capa: `Dom Casmurro - QA46 EPUB`
   e `Dom Casmurro - QA46 PDF`, autoria `Machado de Assis`. Cada cadastro foi
   salvo inicialmente sem documento e depois recebeu sua cópia pelo seletor
   Android. O Acervo passou a mostrar dois livros distintos.
3. EPUB: cópia privada reportada de 628 KB; abriu sem acionar reprodução.
   Sumário listou capítulos e permitiu selecionar o capítulo I, Do título.
   Capturas inspecionadas mostraram texto nos temas Noturno e Papel; A+ e
   Próxima foram acionados. Não houve medição quantitativa da fonte nem
   validação de todas as páginas, notas ou conteúdo inline/repetido.
4. PDF: cópia privada reportada de 2003 KB; abriu em fluxo, com 199 páginas.
   Sumário permitiu selecionar o capítulo I na página 12; Próxima página
   levou à página 13. A+ e alternância para Noturno foram acionados.
5. Retomada PDF: sair e usar Retomar leitura retornou à página 13; depois de
   `am force-stop br.com.voxlibris`, nova abertura do app e Retomar leitura
   retornaram à mesma página 13 de 199, com controle Papel indicando Noturno.
   O Acervo continuou mostrando ambos os cadastros após o novo processo.
6. Rede permaneceu na configuração existente: **não comprova modo offline**.
   Recursos de voz existentes não foram removidos: **não comprova leitura
   na ausência de voz/modelo**. Reprodução não foi solicitada durante esse
   bloco visual; não houve captura física de saída sonora para provar silêncio.

### Restrição observada no PDF

O leitor mostrou desde a página 1: Conferir extração, áudio limitado antes
da página 1 e Ordem ou colunas suspeitas; confira o original. A capa extraída
apresentou letras separadas. Na página 12, apareceram cabeçalho/paginação e
hifens de quebra preservados. O aviso continuou na navegação para páginas 12/13.
Isso é evidência de limite explícito deste documento, não aprovação de sua
ordem literária, nem comprovação de detector universal. Não foi acionado
Ouvir PDF; a recusa/parada efetiva da narração ainda precisa de ensaio.

### Tentativa de narração EPUB — Dora, 1,0×

- Selecionado novamente o capítulo I. Toque em Ouvir EPUB solicitado às
  13:50:28,699; coleta às 13:50:31 mostrou Cancelar início e Gerando áudio.
- Log do processo 11893 registrou carregamento da biblioteca Sherpa-ONNX e
  configuração Kokoro local, idioma pt-br, com arquivos em voice-resources.
  A presença efetiva desses recursos distingue este bloco do cenário sem voz.
- Coleta concluída às 13:50:50 mostrou Pausar e Dora · 1,0×. Captura inspecionada
  mostrou faixa de destaque sobre o cabeçalho do capítulo. Uma amostra do
  MediaSession do VoxLibris naquele intervalo estava STOPPED, posição 5415 ms;
  outro player existente no aparelho estava PLAYING. Portanto, UI e essa
  amostra não bastam para afirmar áudio contínuo ou sincronização correta.
- Memória pontual após iniciar: PSS 770349 KB, RSS 895093 KB, swap PSS 316 KB.
  Não é pico de consumo nem medição do preparo integral.
- Pausa solicitada antes da coleta de 13:51:13, que mostrou Parando e Gerando
  áudio. Às 13:51:32 o botão voltou a Ouvir EPUB e apareceu Leitura visual,
  ponto de áudio preservado. Não se mediu a duração física até cessar o som.
- Recorte de 350 entradas do log do processo, filtrado por falha fatal,
  AndroidRuntime, SQLiteException e OutOfMemoryError, sem correspondências.
- **Qualidade auditiva, correspondência do destaque e toque ao primeiro áudio
  não aprovados.** Não existe timestamp da saída sonora; esses horários de
  UI não medem a meta de 5 s com motor descarregado, nem as demais metas.
  Aguardar relato humano do trecho antes de aprovar ou diagnosticar cortes.

### Achados e próximos passos

#### Retorno humano sobre o trecho Dora a 1,0×

O leitor respondeu inicialmente sim à pergunta composta sobre inteligibilidade,
pausas/cortes e destaque. Para evitar interpretar essa resposta como aprovação
de todos os aspectos, foi perguntado especificamente se percebeu pausas ou
cortes indevidos no áudio da Dora. Resposta explícita: **Não**.

Resultado restrito ao trecho ouvido: **o leitor não percebeu pausas ou cortes
indevidos**. Isso não aprova a reprodução contínua por 30 minutos, outras vozes,
velocidades, Bluetooth/carro ou a latência. Inteligibilidade ainda não tem
confirmação separada inequívoca.

Em seguida foi perguntado se o destaque no texto acompanhou corretamente a
sentença narrada. Resposta explícita: **Não**. Resultado: **sincronização visual
reprovada no trecho EPUB com Dora a 1,0×**. A ausência de cortes percebidos não
aprova o destaque. Falha aberta, sem causa atribuída nem correção presumida.
A captura local do bloco mostra destaque no cabeçalho do capítulo I, mas não
registra a fala simultânea; isoladamente não identifica qual sentença deveria
estar destacada. É necessário delimitar o comportamento e reproduzi-lo com
correspondência verificável entre sentença reproduzida e destaque.

Esclarecimento posterior do leitor: o destaque estava **atrasado**, marcando
um trecho anterior ao que a voz narrava. O sintoma não é ausência de pintura
nem apenas um pedido de mudar a cor. A causa e a duração do atraso continuam
não determinadas. A correção precisa detectar a defasagem na transição entre
sentenças, não apenas verificar que o destaque eventualmente aparece.

Baseline automatizada após o relato: executado em android/, com JDK 17 e
ANDROID_HOME apontando para o SDK local:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.NarrationSessionsTest' --console=plain
```

Resultado: BUILD SUCCESSFUL em 1 min 1 s, com compilação Kotlin de produção e
testes. Essa suíte existente passou mesmo com o defeito físico relatado; não
é reprodução automatizada do atraso. Instrumentação não foi executada e nenhum
APK foi instalado. Necessário acordar os pontos públicos de teste antes de
escrever a regressão temporal e confirmar o defeito antes de corrigir.

- Detalhes dos livros ainda dizem que a narração será disponibilizada em outra
  etapa, embora o leitor exponha Ouvir e o motor esteja presente. Texto
  desatualizado observado; não corrigido nem encoberto por aceite nesta sessão.
- Retomada PDF e cadastro têm evidência parcial real, mas nenhum critério
  integrado está completo. Ainda faltam bibliotecas/avaliações, offline/sem voz,
  sincronização, preparo, 30 minutos, Bluetooth/carro, outras vozes, velocidades,
  medições confiáveis, dados/recuperação e aceite explícito.
- Capturas locais de apoio em `C:/Android/issue46-*.png`, não versionadas;
  capturas transitórias não são evidência de estado final. Não publicar imagens
  com notificações pessoais. O aparelho foi deixado no EPUB, sem reprodução
  solicitada em andamento. Sem instalação, exclusão de dados ou login online.

## Correção técnica do atraso de destaque — TDD

O leitor autorizou dois pontos de teste: ordenação no caso de uso público de
narração e correspondência temporal no leitor EPUB real. O aceite auditivo do
produto continua distinto dos testes descritos aqui.

### Vermelho antes da correção

1. Acrescentada regressão em NarrationSessionsTest com armazenamento de posição
   suspenso na fronteira de persistência. O player já reportava áudio audível
   em 600 ms, mas o estado público audible permanecia nulo até salvar o ponto.
   O teste falhou com expected ReadingPoint, but was null. Execução focada:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.NarrationSessionsTest.audible sentence is published without waiting for slow position persistence' --console=plain
   ```

2. O emulador API 36 encerrou antes de aparecer no ADB em duas tentativas,
   com e sem aceleração. Não foi declarada execução de testes nesse emulador.
3. Para não atualizar a instalação pessoal, APKs de QA foram gerados com um
   init script Gradle local fora do repositório. Identidades verificadas pelo
   aapt2 antes de instalar: br.com.voxlibris.qa46 e br.com.voxlibris.qa46.test.
   O teste recusa aparelhos físicos quando o alvo não é esse pacote isolado.
   O applicationId normal do projeto não foi alterado.
4. EpubNarrationTimingTest executou no S24 FE com Room, Readium, Opus e Media3
   reais. Síntese substituída por PCM senoidal; documento com hash exclusivo,
   preparo e armazenamento próprios do pacote QA. Nenhuma voz Kokoro foi
   baixada nem os recursos do aplicativo pessoal foram acessados.
5. Antes da alteração de apresentação, o teste Android falhou: esperava
   Capítulo um, A mesma frase., A mesma frase.; recebeu três destaques nulos
   quando a apresentação liberava o início de cada sentença. A correção
   unitária já estava presente nessa execução, isolando a falta de destaque
   na entrega da apresentação como outra dependência temporal inadequada.

### Mudanças mínimas e verde

- O estado de sentença audível passa a ser publicado antes de esperar a
  gravação da posição. O ponto confirmado só muda depois de persistido.
- A apresentação EPUB agora aplica o destaque da sentença, além de verificar
  sua visibilidade, antes de liberar o player. O acompanhamento de áudio e
  as reapresentações existentes continuam ativos.
- A regressão unitária passou. Ela também verifica que o estado de ponto
  confirmado não antecipa a conclusão da gravação.
- A regressão Android original passou em 33,670 s. Foi ampliada para observar
  também o destaque na notificação de sentença audível e executada em Papel e
  Noturno: **2 testes aprovados**, 63,918 s, no pacote QA do S24 FE.
- Os testes comparam as três primeiras ocorrências em ordem, incluindo frases
  repetidas. Não demonstram todas as transições de Dom Casmurro, capítulos,
  inline, mudanças de velocidade, latência física ou fidelidade auditiva.

### Verificação integral

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

Comando sem o init script de QA, concluído em 56 s: **140 testes JVM, zero
falhas/erros/ignorados; lint com zero erros e 23 avisos**. Os APKs normais foram
reconstruídos, mas não instalados no aparelho. A instrumentação executada
limita-se aos dois testes de sincronização, não à suíte Android completa.

PackageManager confirmou depois dos testes que br.com.voxlibris continua na
versão 0.1.1/versionCode 2, com instalação inicial e última atualização
inalteradas. A correção **ainda não está instalada nesse aplicativo**.

### Revisão do fixture e verificação visual independente

A revisão Standards apontou dois problemas no teste inicial: consultar o nome
privado do registro CSS não comprova pintura visível, e a proteção do fixture
começava depois de mutações e podia interromper a limpeza na primeira falha.

- O teste agora deriva retângulos dos seletores e offsets públicos das três
  ocorrências, usando APIs DOM padrão. Após uma barreira de quadro da WebView,
  captura a tela e verifica a pintura âmbar nesses retângulos. Exige somente a
  ocorrência esperada destacada, tanto na entrega da apresentação quanto na
  observação do estado público audível. Não consulta registros CSS, nomes de
  elementos de destaque nem variáveis privadas de renderização.
- Recursos e restaurações são registrados dentro da proteção, desde a abertura
  do banco e antes da importação. Todas as liberações são tentadas mesmo se o
  flush ou outra etapa falhar; erros de limpeza são preservados como suprimidos.
  Falhas do observador são encaminhadas ao teste, permitindo seu encerramento
  protegido em vez de uma exceção não tratada no lifecycleScope.
- O oracle por pixels reprovou os dois temas em 64,558 s, mesmo com o primeiro
  ajuste temporal. As capturas locais mostraram a faixa acima do texto: os
  retângulos da sentença estavam em coordenadas de viewport, mas os filhos da
  camada visual usavam sua própria origem. O registro CSS correto mascarava
  esse deslocamento na versão inicial do teste.
- A camada agora desconta sua origem real ao posicionar cada faixa. Essa
  alteração isolada corrigiu a terceira ocorrência, mas a segunda continuou
  sem destaque: a atualização assíncrona de estado não audível podia limpar a
  apresentação da próxima sentença enquanto ela era preparada. A atualização
  agora ignora esse intervalo, observa o estado atual e reage também à mudança
  de preparação, inclusive para limpar após seu cancelamento.
- Com ambas as correções, o teste Papel passou em 35,457 s. Removidas as sondas
  temporárias, a versão final passou em Papel e Noturno: **OK (2 tests)**,
  **66,602 s**, no pacote isolado do S24 FE. O oracle visual tornou-se vermelho
  com a implementação anterior e verde com a correção; o verde anterior baseado
  apenas no registro CSS não é considerado evidência de pintura correta.

Execução final da instrumentação, após build dos APKs QA e verificação de suas
identidades com aapt2:

```powershell
adb -s RQCY4048S2F shell am instrument -w -r -e class br.com.voxlibris.EpubNarrationTimingTest br.com.voxlibris.qa46.test/androidx.test.runner.AndroidJUnitRunner
```

Repetido o comando de verificação integral sem init script: **BUILD SUCCESSFUL
em 30 s; 140 testes JVM, zero falhas/erros/ignorados; lint com zero erros e 23
avisos**. APKs normais reconstruídos, não instalados. O teste JVM focado em
NarrationSessionsTest também passou: dez casos, zero falhas/erros/ignorados.

As capturas diagnósticas locais não são publicadas por conterem a barra de notificações do aparelho.
O teste aguarda quadros e altera a duração da entrega de apresentação; não mede
latência de início, precisão audiovisual em milissegundos nem sincronização
auditiva com uma voz real. A observação do estado audível de Media3 não
substitui ouvir e confirmar Dora com Dom Casmurro no aplicativo corrigido.

### Revisão Spec: interrupção entre apresentação e player

A revisão Spec não encontrou desvio de escopo. Registrou o aceite físico ainda
parcial e a falta de cobertura de cancelamento/falha depois da apresentação.
Apontou também um risco P2: pintar enquanto audible ainda é nulo pode deixar
destaque órfão se o efeito não reagir ao encerramento da preparação.

- Duas regressões de NarrationSessionsTest suspendem exatamente a gravação
  posterior ao callback público de apresentação. Uma pausa enquanto a gravação
  está suspensa; a outra libera a espera e faz a gravação falhar. Ambas verificam
  que o player nunca iniciou, o estado encerrou a preparação e o ponto anterior
  continua recuperável. Os doze casos da classe passaram.
- Duas regressões adicionais do leitor real interrompem o callback de
  apresentação depois de verificar sua pintura: pausa no tema Papel e falha
  deliberada na fronteira de apresentação no Noturno. Após encerrar o estado
  ativo/preparação/parada, exigem ausência de pintura nos retângulos das
  ocorrências e nenhuma emissão audível. Não simulam falha de Room no Android;
  essa fronteira de persistência é exercitada no teste JVM descrito acima.
- Para comprovar o risco, removida temporariamente somente a chave preparing
  do efeito de destaque. A regressão de pausa falhou em **31,030 s**: esperava
  nenhum retângulo pintado depois da parada e encontrou o primeiro capítulo
  ainda destacado. A chave foi restaurada; nenhuma reversão temporária ficou
  no código de produção.
- A primeira execução ampliada teve três aprovações e uma falha de captura na
  primeira apresentação Noturna, antes de disparar a falha deliberada. O oracle
  ainda lia a geometria antes de aguardar o quadro. A leitura foi movida para
  depois da barreira visual, aproximando geometria e captura do mesmo quadro,
  sem polling pelo destaque nem relaxar o critério de pintura. O caso isolado
  passou em **32,038 s**. Isso não demonstra por si só ausência de flakiness.
- A repetição dos quatro casos ainda teve três falhas, portanto mover somente
  a leitura da geometria não foi tratado como solução. Sondas temporárias de
  estado e imagem foram usadas para distinguir a camada DOM da imagem capturada.
  Foram removidas do teste final, que continua independente dos nomes privados.
- O oracle final aguarda a confirmação de quadro após o callback visual da
  WebView (API 29+, como neste aparelho API 36), lê a geometria pública e usa
  PixelCopy da janela, em coordenadas de janela. Em APIs anteriores mantém a
  barreira por quadros de animação; esse fallback não foi validado no aparelho.
  Não há polling pela cor esperada, repetição da asserção até passar ou espera
  temporal arbitrária. O bitmap é liberado também se a coleta for cancelada.
- A primeira execução com confirmação de quadro/PixelCopy aprovou os quatro
  casos em **134,498 s**. Isso inclui pintura ordenada nos dois temas, pausa
  antes do player e falha da apresentação antes do player.
- A versão final, incluindo liberação do bitmap em cancelamentos, repetiu os
  quatro casos: **OK (4 tests), 135,738 s**. São duas execuções consecutivas
  aprovadas com esse oracle, não uma garantia de ausência futura de flakiness.

### Resultado final das revisões e validação técnica

- **Standards:** dois achados P2 tratados: acoplamento ao registro privado de
  destaque e proteção incompleta do fixture. O teste final observa pintura e
  todas as etapas de limpeza são tentadas independentemente.
- **Spec:** um risco P2 tratado e a lacuna de regressão coberta: o encerramento
  da preparação dispara a limpeza, validada em pausa e falha antes do player.
  As duas novas regressões JVM exercitam o checkpoint posterior à apresentação.
  O outro requisito parcial, aceite humano integrado da #46, continua pendente.
  Nenhum desvio de escopo foi apontado; a revisão externa foi estática sobre o
  WIP inicial, e os ajustes e revalidações posteriores foram feitos localmente.
- Último build normal, sem init script QA: **BUILD SUCCESSFUL em 25 s**, com
  **142 testes JVM, zero falhas/erros/ignorados; lint com zero erros e 23 avisos**.
  A classe NarrationSessionsTest contém doze casos aprovados. A instrumentação
  física limita-se aos quatro casos descritos, não à suíte Android completa.
- APKs normais reconstruídos, não instalados. O PackageManager continua
  informando br.com.voxlibris 0.1.1/versionCode 2, instalação inicial em
  2026-10-28 18:49:52 e última atualização em 2026-10-29 10:48:52. A atualização
  assinada para repetir Dora com o documento real ainda precisa ser preparada;
  não houve alteração dessa instalação nem fechamento da issue.

### Reprodução no pacote físico isolado

O init script local de QA não faz parte do aplicativo e não altera seu ID
normal. Seu conteúdo para reproduzir a execução física é:

```groovy
gradle.beforeProject { project ->
    project.pluginManager.withPlugin('com.android.application') {
        project.extensions.getByName('androidComponents').finalizeDsl { android ->
            android.defaultConfig.applicationId = 'br.com.voxlibris.qa46'
            android.defaultConfig.testApplicationId = 'br.com.voxlibris.qa46.test'
        }
    }
}
```

Usado com `-I C:/Android/issue46-qa.init.gradle` no build de assembleDebug e
assembleDebugAndroidTest. Antes de cada instalação foram conferidos os IDs
nos APKs com aapt2; somente esses dois pacotes QA foram instalados com `-r`.
Não usar APK com ID normal nessa etapa nem remover a instalação pessoal.

### Pendência de aceite físico

Revisar o diff e repetir o trecho com Dora no APK corrigido, usando os recursos
reais e os documentos do leitor, antes de aprovar a sincronização física.
O sucesso dos tons sintéticos não transfere aceite para Kokoro ou outra voz.
Os demais critérios integrados continuam pendentes; sem release, merge ou
fechamento automático de issue/spec/mapa.

## Continuação física — atualização autorizada e Dora real, 29/10/2026

Registro iniciado às 18:48 e consolidado às 18:55 (America/Sao_Paulo).
Esta seção atualiza o estado histórico acima: a instalação pessoal agora recebeu
a correção. Não altera retrospectivamente as condições dos testes anteriores.
O responsável autorizou atualização sobreposta com o mesmo certificado de
desenvolvimento, versionCode 3, e continuação do roteiro físico.

### Proteção dos dados e identidade

- Fonte: commit d3b2d4c, branch test/46-validacao-integrada, árvore limpa antes do
  build. Nenhuma alteração de código, esquema Room ou fallback de migração.
- Antes da atualização, exportado backup protegido pela interface pública, com
  documentos incluídos. Resultado: 2 documentos, 2178027 bytes; PBKDF2 com 725128
  iterações em 418 ms, AndroidOpenSSL. Senha recebida por campo privado, não
  registrada neste relatório nem nos logs de QA.
- Backup copiado para armazenamento local fora do Git. SHA-256:
  5099417dede07c9e2a32a1a5f431f6883c7f2d05f7c0497a2f168dbf2523d1b4.
- Inspeção pelo fluxo Restaurar backup → Inspecionar backup sem substituir:
  2 livros, 2 documentos disponíveis, 0 ausentes. Selecionado Manter dados atuais;
  nenhuma restauração/substituição de registros executada.
- APK instalado anterior extraído com adb pull e assinatura verificada com
  apksigner. Certificado Android Debug, SHA-256 público:
  3922768d7a2173e9b92cfe20392fab9ef94e2c8dfe39661414a5b16c29a28518.
  A chave local de desenvolvimento apresentou exatamente o mesmo fingerprint.
  Não foi gerada nem selecionada uma nova identidade de distribuição definitiva.
- Candidato não depurável: br.com.voxlibris, versionCode 3, versionName 0.1.2,
  assinado explicitamente com essa chave de desenvolvimento. Isso não transforma
  o certificado de desenvolvimento em identidade definitiva de distribuição.
- SHA-256 do APK candidato:
  05c6815bffbc9a64ccd5c21ddc4919fe637145a50661d3d148077aa097b449dd.
- Build assembleRelease com propriedades voxVersionCode=3 e voxVersionName=0.1.2,
  sem daemon/cache de configuração: BUILD SUCCESSFUL em 1 min 40 s. Variáveis de
  assinatura restritas ao processo e removidas no finally. verify-release-apk.ps1
  aprovou candidato e comparação com o APK anterior: mesmo pacote/certificado,
  versão estritamente maior e candidato não depurável.
- Instalação exclusivamente com adb install -r: Success, 5224 ms no cronômetro
  do host, incluindo transporte ADB/instalador. Sem uninstall, pm clear ou downgrade.
  PackageManager confirmou 0.1.2/3, atualização em 29/10/2026 às 18:48:06;
  primeira instalação permaneceu em 28/10/2026 às 18:49:52, com os mesmos inodes
  CE/DE. Espaço disponível antes da atualização: aproximadamente 22 GB.

### Dados e leitura offline observados

- Reabertura após atualizar: EPUB exibiu a mesma posição visual do sumário antes
  e depois, fonte ampliada, tema Papel e seletor Dora · 1,0× preservados. Capturas
  comparativas mantidas apenas no diretório local privado de QA.
- PDF continuou disponível como cópia privada, abriu na página 13 de 199,
  preservando a retomada anteriormente registrada. Mantém o aviso de ordem/colunas
  suspeitas e áudio limitado antes da página 1. Não houve tentativa de ultrapassar
  o limite nem aprovação da narração desse PDF.
- Modo avião ativado e Wi-Fi desativado para o percurso silencioso. EPUB: abertura
  do capítulo I, aumento de fonte, troca Papel/Noturno e reabertura após force-stop,
  retomando o capítulo com aparência persistida. PDF textual renderizou a página
  13 offline. Nenhum comando de iniciar áudio foi acionado nesse percurso.
- dumpsys media_session mostrou pilha com 0 sessões durante a leitura silenciosa.
  Isto é evidência de ausência de sessão de reprodução, não observação auditiva
  humana universal. Vozes/modelos já estavam instalados e não foram removidos:
  o subcenário sem recursos instalados permanece pendente.
- Ao concluir o percurso offline, restaurados os valores anteriores: modo avião
  desativado e Wi-Fi ativado. Nenhum login, chamada à IA ou autorização de consumo
  online foi realizado.
- Inicializações frias da Activity observadas via am start -W: 193 ms na primeira
  abertura pós-atualização; 201 ms e 242 ms nas reaberturas offline. São tempos de
  Activity informados pelo Android, não tempo até texto renderizado ou áudio.
- A verificação comprova preservação dos conjuntos efetivamente conferidos, não
  uma auditoria exaustiva de todas as tabelas, credenciais ou arquivos privados.

### Dora real a 1,0× — destaque aprovado; fluidez com ressalva

- Iniciada narração imediata no capítulo I do EPUB de referência, com Dora real
  e recursos locais existentes. Não usados tons sintéticos nem pacote QA isolado.
- Captura de tela mostra destaque âmbar sobre a sentença efetivamente renderizada,
  sem o deslocamento espacial observado antes da correção. A relação entre essa
  sentença e o que o leitor ouve foi confirmada pelo responsável na devolutiva
  abaixo. A captura isolada não foi usada como prova de sincronização auditiva.
- MediaSession do pacote pessoal: active=true, PLAYING, speed=1.0, metadados Dora.
  PlaybackService estava em foreground. Não foi aplicado aceite de outra voz.
- Marcador do dispositivo imediatamente antes do comando de toque:
  epoch 1793310800.607; primeira linha AudioTrack setVolume do processo após esse
  marcador: 1793310800.884 (diferença de 277 ms). Trata-se apenas de proxy de
  atividade do pipeline, não de primeiro som audível: não aprova os limites de
  1/3/5 s. O estado carregado/descarregado do motor não foi comprovado nessa medida.
- Uma amostra dumpsys meminfo durante a reprodução: TOTAL PSS 812297 KB,
  TOTAL RSS 919773 KB, TOTAL SWAP PSS 21289 KB, nas unidades da ferramenta.
  Não representa pico, consumo médio ou limite aprovado. Aparelho em carga USB;
  bateria em torno de 44–45%, sem inferência válida de consumo energético.
- Capturas, logs restritos do AudioTrack/MediaSession, backup e APKs permanecem
  localmente em C:/Android/issue46-update, fora do Git. Não publicar backup,
  credenciais ou capturas potencialmente pessoais como artefatos públicos.

### Pendências desta continuação

1. Destaque confirmado pelo responsável para Dora a 1,0×. Investigar a ressalva
   de pausas em algumas mudanças de parágrafo antes de aprovar fluidez; não
   presumir aceite composto nem transferir o resultado para outras vozes/modos.
2. Depois dessa observação com a tela ligada, executar e cronometrar o ensaio de
   pelo menos 30 minutos com tela apagada; registrar estados inicial/final,
   interrupções, Bluetooth e controles do carro quando disponíveis. Foreground e
   PLAYING com tela ligada não comprovam esse requisito. Ensaio não iniciado aqui.
3. Executar imediato 0,9× e preparado 1,15×/1,5×/2,0×; medir primeiro som por método
   auditivo/acústico apropriado. Não confundir seleção de velocidade, setVolume ou
   início da Activity com cumprimento dos limites. Esses ensaios ainda não executados.
4. Continuam pendentes preparo integral/cancelamento/retomada, avaliação das demais
   vozes, restauração efetiva em bancada autorizada e demais critérios da matriz.
   TalkBack segue na #47. Não houve release, push, merge ou fechamento da #46.

### Devolutiva humana e triagem das pausas — aproximadamente 18:58–19:00

- Relato do responsável: “O destaque acompanha perfeitamente. No entanto, há
  certa pausa na narração na troca de alguns parágrafos”. Aceite positivo do
  destaque no cenário atual (EPUB real, Dora, imediato, 1,0×, versão 0.1.2/3).
  Não representa aceite da fluidez, de todas as velocidades, de PDF ou de outra voz.
- Ressalva auditiva registrada como divergência a investigar: pausas perceptíveis
  em algumas transições de parágrafo, ainda sem trecho delimitado ou duração
  informada. Não foram classificadas como prosódia esperada nem como causa técnica
  comprovada. A aprovação anterior de ausência de cortes na versão de referência
  não substitui esta observação na versão atual.
- Consultados somente logs AudioTrack do processo pessoal e estado público de
  reprodução. O aplicativo já estava pausado, a 1,0× no seletor, com ponto
  preservado e sem erro visível. Não foi comandada retomada, alteração de velocidade,
  reinstalação ou limpeza durante esta triagem; não se atribui a pausa a uma causa.
- O histórico contém 43 pares de eventos stop → próximo setVolume. Exemplos de
  intervalos do pipeline: 3057 ms (epoch 1793311045.518 → 1793311048.575) e 4473 ms
  (1793310948.379 → 1793310952.852). São diferenças entre chamadas de API, não
  silêncio medido na saída acústica; não há correlação comprovada com parágrafos.
  O histórico também pode conter ações humanas, portanto não foi usado para
  aprovar/reprovar continuidade nem calcular uma latência auditiva média.
- Evidência local restrita: dora-paragraph-observation.log e pause-context.png,
  em C:/Android/issue46-update. Sem captura de microfone/áudio global do aparelho.
- Ainda falta um gatilho auditivo delimitado e reproduzível para testar a causa.
  Solicitar capítulo e palavras imediatamente antes/depois de uma pausa percebida,
  mais sua duração aproximada; repetir esse trecho sem mudar voz/velocidade.
  Depois comparar o mesmo trecho imediato versus preparado e separar geração,
  apresentação, persistência, transição do player e silêncio do próprio áudio.
  Nenhuma dessas possibilidades foi declarada diagnóstico ou corrigida por hipótese.
- Não iniciado o ensaio de 30 minutos/tela apagada durante esta triagem. A Issue
  #46 permanece parcial e aberta; nenhuma alteração de produção nesta continuação.

### Delimitação da ressalva e comparação controlada — a partir de 19:03

- Complemento do responsável: “Após cada 2 ou 3 parágrafos, havia pausa de cerca
  de 1 segundo”. Frequência e duração são estimativas auditivas humanas, não
  resultado de cronômetro ou análise acústica. Mantém-se o aceite do destaque,
  mas não se aprova continuidade sem ressalvas.
- Para repetir um percurso identificável, iniciado preparo pela interface pública
  do capítulo II, Do livro, do mesmo EPUB, usando Dora. A comparação auditiva será
  feita a 1,0× no mesmo capítulo, primeiro ouvido no modo imediato. Não alterados
  código, certificado, versão, banco de dados ou recursos de voz da instalação.
  O preparo adiciona apenas áudio regenerável pelos fluxos normais do aplicativo.
- Hipóteses ainda não comprovadas: espera por geração do próximo trecho (previsão:
  preparado reduz a ressalva); custo de transição/persistência/apresentação (previsão:
  ressalva também no preparado); silêncio no áudio gerado (previsão: pausa acompanha
  o mesmo ponto nos dois modos). Uma comparação não identifica sozinha o componente
  responsável nem autoriza declarar uma correção.
- Progresso observado no diálogo de preparo: 6 segmentos/17 s de áudio base/21 s
  de preparo; depois 13 segmentos/67 s de áudio base/87 s de preparo; depois 21
  segmentos/100 s de áudio base/131 s de preparo. São valores inteiros apresentados
  pelo app, para segmentos confirmados; incluem mais etapas que somente síntese.
  Não extrapolar para tempo integral do livro nem tratar essa razão como prova
  causal das pausas da narração imediata.
- Uma amostra durante o preparo, às 19:07: TOTAL PSS 816505 KB, TOTAL RSS 895161 KB,
  TOTAL SWAP PSS 39074 KB (dumpsys). Bateria 44%, temperatura reportada 38,2 °C,
  alimentação USB. Não foi medida energia consumida nem pico de memória.
- Estados de progresso preservados localmente em
  C:/Android/issue46-update/preparation-chapter2-observation.log. A confirmação
  auditiva da comparação continua necessária; indicadores do pipeline não
  substituem a percepção de pausa relatada pelo responsável.

#### Capítulo preparado e comparação auditiva iniciada

- Diálogo atingiu Pronto em 29/10/2026 às 19:10:12 na amostragem do host:
  43 segmentos confirmados, 3 min 49 s de áudio base, 308 s de preparo confirmado.
  O tempo exibido é acumulado das etapas de preparo; o polling tem granularidade
  aproximada de 10 s e não mede o instante exato da conclusão. Sem extrapolação
  para o livro inteiro ou cumprimento de uma meta de preparo não especificada.
- Fechado o diálogo e selecionado novamente CAPÍTULO II – Do livro, conferindo
  visualmente o início do capítulo antes da reprodução. O ponto de leitura mudou
  por navegação explícita de QA; isso não é perda de dados causada pela atualização.
- Iniciado Ouvir preparado. O app começou com a preferência 1,15×; em seguida
  selecionado 1,0× · preparado pelo controle público, sem reiniciar a sentença.
  A comparação solicitada vale somente depois desse ajuste, não para os primeiros
  segundos a 1,15×, que não representam aceite formal dessa velocidade.
- Marcador local de início do preparado: epoch 1793311918.221; marcador após
  ajuste a 1,0×: 1793311925.103 (29/10/2026, 19:12:05, America/Sao_Paulo).
  A UI confirmou Dora · 1,0× e Áudio preparado · velocidade aplicada na reprodução;
  MediaSession confirmou PLAYING, speed=1.0 e metadados Dora. Esses marcadores
  não são medidas de primeiro som audível.
- Logs de comparação preservados fora do Git em prepared-comparison-markers.log
  e prepared-comparison-audiotrack.log, no diretório local de QA já indicado.
- Na comparação humana, o responsável confirmou: “Desapareceram”. Resultado:
  pausas de aproximadamente 1 s a cada 2–3 parágrafos não percebidas no trecho
  preparado com Dora a 1,0×. Aceite auditivo restrito a esse percurso; não é uma
  medição acústica ou aprovação de outras vozes, velocidades ou tela apagada.
- A diferença entre modos favorece a hipótese de espera pelo próximo áudio no
  modo imediato, mas não identifica isoladamente a etapa responsável. O modo
  preparado também usa outro caminho de leitura/decodificação. A ressalva no
  imediato continua aberta; não foi aplicada nem declarada correção de produção.

### Controles de velocidade e início do ensaio prolongado — 19:15–19:22

- Exercitados pelo seletor público 1,15×, 1,5× e 2,0× em áudio preparado; a cada
  ajuste a UI mostrou Dora/velocidade/modo preparado e MediaSession confirmou
  PLAYING e speed=1.15/1.5/2.0, respectivamente. Depois restaurado 1,0× preparado,
  confirmado PLAYING/speed=1.0 e pausado pela interface. Observações entre
  19:15:22 e 19:15:47. Não se inferiu ausência de reinício só de offsets, pois
  houve transições naturais de sentença durante as amostras.
- Em seguida selecionado o início do capítulo II e iniciado imediato 0,9×.
  A primeira observação encontrou Gerando áudio neste aparelho e sessão ainda
  pausada; uma observação posterior confirmou Pausar, Dora · 0,9× e MediaSession
  PLAYING/speed=0.9. Pausado pelo controle público. Sem aceite auditivo específico
  de fidelidade/fluidez a 0,9× e sem medida de primeiro som. A espera da inspeção
  de UI não foi tratada como latência do motor.
- Evidências locais: prepared-speed-controls.json e immediate-speed-0point9.txt.
  Confirmação funcional dos controles não substitui avaliação auditiva nessas
  velocidades nem os limites de latência da Issue #46.
- Iniciado pela interface um novo preparo 30 minutos a partir do ponto · Dora.
  O início reutilizou segmentos já preparados: amostra às 19:22:27 mostrou
  36 segmentos confirmados/3 min 22 s de áudio base/0 s de preparo confirmado.
  Esse valor não comprova geração instantânea; já havia áudio do capítulo II.
- O ensaio longo usa automação local fora do Git, sem reinstalação ou acesso ao
  banco privado. Ela identifica especificamente a tarefa de 30 minutos, espera
  Pronto, exige modo preparado/Dora/1,0× e só então apaga a tela e cronometra
  1800 s com amostras de MediaSession/estado de energia. Qualquer falha mantém
  o resultado incompleto; não transfere o estado de outra tarefa para esta.
- Durante o preparo, manter tela ligada via USB foi ativado temporariamente
  (stay_on_while_plugged_in: 0 → 2). A automação restaura 0 antes de apagar a tela
  e em sua limpeza; não muda volume ou rede. Uma primeira chamada do script
  falhou por leitura de UTF-8 como ANSI pelo PowerShell 5.1, antes de iniciar
  qualquer preparo; a limpeza restaurou 0 e preservou o app. A execução seguinte
  lê UTF-8 explicitamente. Não se trata de falha do aplicativo.
- Ensaio planejado na saída disponível do telefone, em carga USB. Bluetooth,
  carro e interrupções reais não ficam aprovados por esse percurso. Logs e
  resultado local: C:/Android/issue46-update/screenoff-acceptance.json.
  No início deste registro, o preparo está em andamento: ainda não há resultado
  dos 30 minutos com tela apagada nem inferência válida de consumo de bateria.

#### Interrupção da observação antes do ensaio — 19:27

- A automação encerrou às 19:27:22 com resultado incomplete: perdeu a tarefa de
  30 minutos na superfície visível, sem substituir essa evidência pelo status
  Pronto do capítulo preparado anteriormente. A leitura posterior da hierarquia
  exibiu somente com.android.systemui, não os controles do leitor. Não se atribui
  esse evento a defeito do aplicativo, bloqueio de tela ou ação do responsável
  sem evidência suficiente. A inspeção do keyguard às 19:28 não indicou bloqueio.
- Última amostra confirmada, às 19:26:56: 98 segmentos, 6 min 47 s de áudio base,
  268 s de preparo acumulado. Essa é a última contagem observada, não auditoria
  do total final; os segmentos já confirmados são retomáveis pelo fluxo público.
- A limpeza executou e confirmou a restauração de stay_on_while_plugged_in=0.
  Não houve desinstalação, limpeza do app, descarte de preparo nem downgrade.
  Nenhum teste de reprodução com tela apagada foi iniciado: ScreenOffSeconds=0.
- Para continuar com supervisão humana, manter o leitor/preparo visível enquanto
  a síntese trabalha e retomar a tarefa existente, sem criar outra ou apagar
  segmentos. Somente após confirmar os 30 minutos preparados deve começar a
  contagem de 1800 s de reprodução com a tela apagada. O desaparecimento das
  pausas no comparativo curto não é aceite automático desse percurso prolongado.

### Retomada no Galaxy S24 FE — 29/11/2026

- Retomada pela interface da mesma tarefa de Dora, inicialmente pausada com
  119 segmentos e 8 min 21 s confirmados. A primeira observação perdeu a janela
  de preparo às 09:31. O leitor ainda indicava geração em andamento e reabrir
  a janela confirmou 166 segmentos e 11 min 42 s. Acompanhada a mesma tarefa
  até Pronto às 09:57:21, com 397 segmentos e 30 min 2 s de áudio base.
  Durante a geração, o visor ficou ligado via USB. Restaurado o valor 0
  de `stay_on_while_plugged_in` ao concluir.
- A partir do ponto salvo, o app informou falta de áudio preparado. O ensaio
  então começou no início de CAPÍTULO II – Do livro, que tinha preparo completo
  e se sobrepunha ao trecho de 30 minutos. Na primeira tentativa desse ponto,
  a amostra ainda encontrou o visor em DOZE durante a transição. A medição
  parou com 0 s confirmados. O responsável desbloqueou o aparelho para
  repetir o percurso.
- Na repetição, foram temporariamente desativadas a exibição permanente
  e a indicação de carga no visor (`aod_mode` e `aod_charging_mode`).
  A contagem usou a primeira confirmação de `mScreenState=OFF` com
  `mWakefulness=Dozing`, às 09:59:59. O playback preparado de Dora a 1,0×
  foi identificado pela interface e pela MediaSession do livro de teste.
- Às 10:18:50, o log do Android registrou uma solicitação de foco de áudio
  por uma notificação do System UI e a passagem imediata da MediaSession
  do VoxLibris a PAUSED. A notificação devolveu o foco às 10:18:51 e a
  reprodução permaneceu pausada. A última amostra PLAYING ocorreu às
  10:18:45, 18 min 46 s após a confirmação do visor OFF. O visor seguia
  apagado quando a pausa foi confirmada. A automação encerrou o ensaio
  e restaurou os valores 1 de `aod_mode` e `aod_charging_mode`.
- Com autorização do responsável, iniciou-se uma nova contagem às 10:20:08
  pelo mesmo capítulo, com Não Perturbe em modo somente alarmes. A pausa por
  notificação permanece registrada como resultado da execução anterior.

#### Resultado da repetição com tela apagada

- No Galaxy S24 FE, versão 0.1.2 (3), o ensaio de áudio preparado de Dora a
  1,0× completou 1801,874 s (30 min 1,874 s), de 10:20:08 a 10:50:10,
  com USB conectado e Não Perturbe em modo somente alarmes. As 306 amostras
  registraram visor OFF e estado de energia Dozing. A MediaSession registrou
  PLAYING em 285 amostras. Os 15 estados STOPPED e 6 BUFFERING transitórios
  voltaram a PLAYING nas respectivas rechecagens, sem intervenção.
- O teste mede os estados do Android por amostragem. A escuta contínua, a
  autonomia fora da carga USB e os controles por Bluetooth ou carro
  ficam fora deste resultado.
- Memória no início e no fim, respectivamente, em KB conforme dumpsys:
  PSS 205500 e 155176, RSS 274093 e 211896, swap PSS 56035 e 61029.
  São duas amostras pontuais.
- Ao fim, enviado o comando de pausa e confirmado PAUSED. Verificados
  os valores restaurados: `zen_mode=0`, `aod_mode=1`,
  `aod_charging_mode=1` e `stay_on_while_plugged_in=0`.
- Evidências locais em C:/Android/issue46-update:
  screenoff-acceptance-20261129.json (preparo),
  screenoff-playback-retry-20261129.json e screenoff-focus-loss-20261129.log
  (interrupção por notificação), screenoff-playback-dnd-20261129.json
  (repetição concluída).

### Ensaio supervisionado por Bluetooth — 29/11/2026

- No Galaxy S24 FE com a versão 0.1.2 (3), iniciado às 10:55:05 o mesmo
  Dom Casmurro - QA46 EPUB, pelo início do capítulo II, com áudio já
  preparado de Dora a 1,0×. A interface confirmou voz, velocidade e modo,
  e o AudioTrack ativo do VoxLibris usou a porta 2113, identificada como
  saída Bluetooth A2DP. O responsável ouviu o trecho sem perceber cortes
  antes da interrupção.
- Na primeira ida e volta entre apps, o leitor ainda tocava e a troca
  de foco não foi confirmada. Na tentativa seguinte, o Android registrou
  a solicitação de foco do YouTube às 10:56:54, seguida pelo abandono do
  foco pelo VoxLibris. Ao voltar ao leitor, a narração continuava pausada.
  A interface informou a interrupção e a preservação do ponto, e a
  MediaSession registrou PAUSED no offset de 1519 ms da sentença.
- O primeiro toque em Ouvir preparado às 10:57:56 manteve PAUSED no mesmo
  offset, embora houvesse nova solicitação de foco. No segundo toque,
  às 10:58:51, a MediaSession voltou a PLAYING a 1,0× a partir dos mesmos
  1519 ms. Confirmado AudioTrack ativo na mesma saída A2DP após retomar.
  Pela escuta e pela observação do leitor, o responsável confirmou
  retomada na mesma frase, destaque acompanhando a narração e ausência
  de cortes percebidos no trecho ouvido após retomar.
- Encerrado pelo botão Pausar, com PAUSED confirmado às 10:59:18.
  Ficam pendentes a causa do primeiro toque sem retomada, a repetição
  para verificar retomada no primeiro toque e o ensaio de controles
  por fone ou carro. A observação de fluidez cobre os trechos ouvidos
  neste ensaio e este dispositivo Bluetooth.
- Evidências locais em C:/Android/issue46-update, nos arquivos
  bluetooth-resume-20261129.log e bluetooth-focus-20261129.log.

#### Repetição da interrupção pelo YouTube — 11:01–11:03

- Repetido no mesmo EPUB, a partir do capítulo II, com Dora preparada a 1,0×.
  Confirmados PLAYING e AudioTrack na porta A2DP 2113 antes da interrupção.
  O YouTube solicitou foco às 11:01:55 e o VoxLibris o abandonou. Ao voltar
  ao leitor, a MediaSession estava PAUSED em 0 ms da sentença, com 9180 ms
  em buffer. O leitor informou que o ponto foi preservado. O YouTube ainda
  constava na pilha de foco com GAIN.
- **A falha reapareceu no primeiro toque.** O toque marcado às 11:02:23 foi
  seguido de pedido do VoxLibris às 11:02:23.952 (USAGE_MEDIA,
  CONTENT_TYPE_SPEECH, ganho permanente). A pilha passou a mostrar o
  VoxLibris com GAIN e sem perda registrada, substituindo o YouTube.
  Esse foi o resultado observado na pilha. O retorno numérico da API
  não foi capturado. Nas 14 amostras após o toque e na checagem final
  do primeiro toque, a MediaSession permaneceu PAUSED a 0 ms, e o
  AudioTrack terminou ocioso. As evidências foram salvas antes do
  segundo toque.
- No segundo toque, às 11:02:51, a MediaSession voltou a PLAYING a 1,0×
  em 0 ms, avançou para 2502 ms e confirmou AudioTrack ativo na mesma
  porta A2DP. O responsável confirmou pela escuta a mesma frase e
  visualmente o destaque sincronizado após a retomada. O teste encerrou
  com o leitor pausado. A causa da pausa após recuperar o foco fica
  pendente. Evidência local em
  C:/Android/issue46-update/bluetooth-focus-retest-20261129.log.

### Diagnóstico instrumentado do primeiro toque — 29/11/2026

- Reproduzido no S24 FE no pacote isolado `br.com.voxlibris.qa46`, em
  build debug do commit `d3b2d4c` com Media3 1.8.0. Mesmo EPUB, capítulo II
  preparado com Dora a 1,0×, saída A2DP na porta 2113. Os breakpoints JDWP
  da primeira coleta atrasaram a interface. A comparação abaixo vem de uma
  segunda reprodução com logs no app e no Media3, sem depurador anexado.
- A interrupção pelo YouTube gerou callback `AUDIOFOCUS_LOSS=-1` às
  11:29:14.428. O serviço registrou `playWhenReady=false` por perda de
  foco (razão 2), publicou o extra de interrupção e o cliente respondeu
  com `pause()`. A sequência voltou a se repetir enquanto o leitor
  estava pausado. A MediaSession preservou 4999 ms da sentença.
- **Primeiro toque.** O cliente enviou `play()` a 4999 ms às
  11:29:41.527. A primeira divergência após o comando foi o serviço
  voltar a sinalizar perda de foco às 11:29:41.528. O cliente recebeu
  novamente `EXTRA_INTERRUPTED=true` e enviou `pause()` às 11:29:41.529.
  O ExoPlayer recebeu `setPlayWhenReady(true)` às 11:29:41.532 e
  `setPlayWhenReady(false)` às 11:29:41.535. A chamada efetiva a
  `AudioManager.requestAudioFocus()` começou às 11:29:41.545 e retornou
  `1 (AUDIOFOCUS_REQUEST_GRANTED)` às 11:29:41.549. O player passou de
  BUFFERING a READY, ainda pausado. As 18 amostras da MediaSession após
  o toque permaneceram PAUSED a 4999 ms.
- **Segundo toque.** Enviado `play()` no mesmo offset às 11:30:15.993.
  Não houve novo pedido à API nem callback de perda ou extra de
  interrupção verdadeiro entre o comando e o início do áudio. O
  ExoPlayer manteve `playWhenReady=true`, passou de BUFFERING a READY
  e registrou `isPlaying=true` às 11:30:16.068. A MediaSession mostrou
  PLAYING a partir de 4999 ms e depois avançou a 7421 ms, a 1,0×.
- **Causa demonstrada no percurso capturado.** O callback de extras
  de interrupção em `Media3SentencePlayer.onExtrasChanged` envia uma
  pausa que se sobrepõe ao primeiro comando de retomada. O foco é concedido,
  porém o player já recebeu a ordem de pausar. A sequência também explica
  por que atingir READY não implica voltar a tocar. Ficam por validar
  a correção e sua cobertura de regressão, incluindo a origem da
  reemissão dos eventos de perda no Media3.
- Evidências locais em `C:/Android/issue46-update` nos arquivos
  `qa46-focus-two-taps-excerpt.log` (trechos com carimbo do dispositivo),
  `qa46-focus-instrumented.log` (captura completa) e
  `qa46-two-taps-markers.log` (marcas e amostras). O APK isolado original
  foi reinstalado após a coleta. A instrumentação ficou na árvore
  descartável `C:/Android/issue46-focus-worktree`.

### Correção e revalidação da retomada por Bluetooth — 29/11/2026

- O teste instrumentado `firstPreparedResumeAfterFocusLossPlaysAndNextLossRequiresExplicitResume`
  usa o player e o serviço reais, áudio Opus preparado, uma segunda solicitação
  de foco de mídia e um controlador observador. A versão anterior publicou 200
  sinais de interrupção em 300 ms após uma única perda, em vez de um. Remover
  apenas a pausa enviada pelo callback de extras reduziu a contagem para três.
  Com isso e a publicação única por interrupção no serviço, o teste passou:
  retomada explícita no primeiro comando, nova perda sinalizada e pausa
  mantida após o outro solicitante liberar foco, até outro comando explícito.
  A regra de ActivityScenario evita a incompatibilidade observada do Espresso
  com InputManager.getInstance no aparelho para estes testes de serviço.
- Revalidação no APK isolado `br.com.voxlibris.qa46`, no S24 FE, mesmo EPUB,
  trecho preparado do capítulo II, Dora a 1,0×, AudioTrack na porta A2DP 2113.
  Após a primeira interrupção pelo YouTube, o leitor voltou pausado em
  3146 ms. Um toque em Ouvir preparado às 11:41:18 retomou a partir dos
  mesmos 3146 ms e avançou a 5553 ms. O responsável confirmou a mesma
  frase pela escuta e o destaque sincronizado no leitor.
- Após nova interrupção pelo YouTube, a MediaSession continuou PAUSED
  em 1636 ms mesmo depois de voltar ao leitor. A reprodução saiu da pausa
  somente com o toque explícito às 11:42:47, em PLAYING no mesmo offset.
  O ensaio terminou com a reprodução pausada.
- `:app:testDebugUnitTest` e `:app:lintDebug` passaram. Na execução da
  classe PlaybackServiceTest, três dos cinco casos passaram, incluindo a
  regressão nova. Os outros dois falharam também no APK anterior com o
  mesmo runner: recuo de poucos milissegundos na medição inicial após
  perda de foco e timeout na preparação do fixture do teste em segundo
  plano. O APK isolado corrigido foi reinstalado ao final da comparação.
- Evidências locais em `C:/Android/issue46-update`: `focus-regression-red.log`,
  `focus-regression-green.log`, `focus-regression-service-suite.log`,
  `focus-regression-baseline-other-cases.log`, `focus-regression-ci.log`
  e `qa46-fixed-physical.log`.

### Atualização 0.1.3 (4) e próxima bateria física — 29/11/2026

#### Build, atualização sobreposta e retomada pessoal (`br.com.voxlibris`)

- Gerado APK não depurável a partir do commit `6ee3898` com `voxVersionCode=4`
  e `voxVersionName=0.1.3`, assinado com o mesmo certificado emparelhado
  (`3922768d7a2173e9b92cfe20392fab9ef94e2c8dfe39661414a5b16c29a28518`), sem
  alteração de esquema Room nem inclusão de código de teste.
- SHA-256 do APK `voxlibris-0.1.3-v4-development.apk`:
  `32ab3aba000a119f327426a28bd3a6e24b0ead0ea3b434fe48e0e95db64168a8`. Validado
  contra `voxlibris-0.1.2-v3-development.apk` via `verify-release-apk.ps1`.
- Atualização sobreposta executada exclusivamente via `adb install -r` (9.351 ms).
  `PackageManager` confirmou `versionCode=4`, `versionName=0.1.3`,
  `lastUpdateTime=2026-11-29 12:14:15`, `firstInstallTime=2026-10-28 18:49:52`,
  `ceDataInode=1180636` e `deDataInode=1180325`. Acervo preservado com ambos
  os livros (`Dom Casmurro - QA46 EPUB` e `Dom Casmurro - QA46 PDF`), preferências
  e áudios preparados existentes.
- Após perda real de foco sobre o `CAPÍTULO II` preparado (Dora a 1,0×, saída
  Bluetooth A2DP), `br.com.voxlibris` ficou `PAUSED` em `244 ms` com o aviso de
  interrupção. Um único toque em **Ouvir preparado** às 12:16:39.001 passou a
  `MediaSession` a `PLAYING` em `244 ms` a `1,0×` (amostra às 12:16:39.503), com
  destaque âmbar sobre a sentença correta em `v4-resumed-playing.png`. O
  responsável confirmou pela escuta e observação a retomada e o destaque com
  Dora a 1,0× em `0.1.3 (4)`.

#### Alternância silenciosa/acompanhada, PDF e corpus pendente (Critérios 2 e 3)

- Em `br.com.voxlibris` (`Dom Casmurro - QA46 EPUB`), após navegar visualmente em
  leitura silenciosa até `CAPÍTULO XXIX – O imperador` (`v4-switch-before.png`),
  o toque em **Ouvir EPUB** iniciou o modo imediato a `1,0×` destacando o título
  exato desse ponto (`v4-switch-after.png`), sem retornar ao ponto anterior.
- Em `br.com.voxlibris` (`Dom Casmurro - QA46 PDF`), a reabertura manteve
  `Página 13 de 199 · PDF em fluxo`, o diálogo `Páginas e capítulos` listou os
  capítulos e o toque em **Ouvir PDF** manteve a narração bloqueada antes da
  página 1 com o aviso explícito de extração suspeita, mantendo a leitura visual.
- Para exercitar cenários ainda ausentes nos livros pessoais sem alterar ou
  excluir dados do acervo pessoal, foram importados no pacote isolado
  `br.com.voxlibris.qa46` (cujo código de produção coincide com `6ee3898`, com
  sugestões online desligadas) os arquivos autorais `corpus-1.epub` e
  `one-column.pdf`:
  - `corpus-1.epub` (Dora real, `1,0×`): confirmados destaque distinto da 1.ª e
    2.ª ocorrências de `"A mesma frase."` (`qa46-rep-3.png`, `qa46-rep-4.png`),
    destaque contínuo sobre nó inline (`<em>trecho inline</em>`, `qa46-rep-5.png`),
    abertura da nota sob demanda (`"Conteúdo da nota, fora da narrativa."`) com
    pausa e retorno sem retomada automática (`PAUSED` mantido na `MediaSession`),
    e transição automática de capítulo (`Capítulo um` → `Capítulo dois`,
    `qa46-ch2-actual.png`).
  - `one-column.pdf` (Dora real, `1,0×`): fluxo limpo sem bloqueio (`Página 1 de
    3 · PDF em fluxo`), abertura de `Notas desta página` (`"Nota sob demanda."`),
    navegação silenciosa até a página 2 seguida de **Ouvir PDF** mantendo o ponto
    na página 2, destaque distinto nas duas ocorrências de `"A mesma frase."`
    (`qa46-onecol-play2.png`, `qa46-onecol-play4.png`) e transição automática para
    a página 3 (`Fim do corpus.`, `qa46-onecol-play6.png`).

#### Latências e avaliação auditiva das velocidades (Critérios 3 e 6)

- Medições do toque ao pipeline (`AudioTrack setVolume` / `AudioPlayerStateMonitor
  state:started`) em `br.com.voxlibris` `0.1.3 (4)`, no mesmo dispositivo e com
  saída Bluetooth A2DP (`latency-all-3.log`):
  - **Preparado (`CAPÍTULO II`, meta ≤ 1 s):** toque `12:44:59.804` →
    `AudioTrack setVolume` `12:45:00.375` = **571 ms (0,57 s)** (`state:started`
    em `12:45:00.381`).
  - **Motor carregado (`CAPÍTULO IV`, meta ≤ 3 s):** toque `12:44:38.496` →
    `AudioTrack setVolume` `12:44:39.218` = **722 ms (0,72 s)**.
  - **Motor descarregado após `am force-stop` (`CAPÍTULO III`, meta ≤ 5 s):**
    toque `12:44:16.654` (`sherpa-onnx` carregado em `12:44:17.159`) →
    `AudioTrack setVolume` `12:44:19.445` = **2.791 ms (2,79 s)**.
- Sequência de escuta supervisionada com Dora em `br.com.voxlibris` `0.1.3 (4)`:
  `1,15×`, `1,5×` e `2,0×` preparados no `CAPÍTULO II` (`MediaSession`
  confirmou `PLAYING` com `speed=1.15/1.5/2.0`), `0,9×` imediato no `CAPÍTULO
  III` (`PLAYING`, `speed=0.9`, após confirmação explícita de `Recomeçar esta
  sentença` na troca de modo) e ~22 s a `1,0×` imediato no `CAPÍTULO III`
  (`v4-listening-sequence.log`, `v4-listening-imm.log`).
- Retorno humano do responsável:
  1. Velocidades (`0,9×` imediato e `1,15×` / `1,5×` / `2,0×` preparado com Dora):
     **todas adequadas**.
  2. Fluidez no imediato `1,0×` (`CAPÍTULO III`): ainda percebeu **"algumas
     pausas bem curtas"** entre parágrafos (mantida a ressalva frente ao modo
     preparado).
  3. Latência percebida ao ouvido: **sim**, compatível com as metas de 1 s / 3 s /
     5 s.

#### Preparo `Livro inteiro` — medição parcial (Critério 4)

- Em `br.com.voxlibris` `0.1.3 (4)`, iniciado `Preparar áudio` → `Livro inteiro ·
  Dora` sobre `Dom Casmurro - QA46 EPUB` (`67.675 palavras` / `380.134
  caracteres`, `v4-fullbook-prep.log`):
  - Antes do início (após reabertura fria): `TOTAL PSS: 544.737 KB`, `TOTAL RSS:
    695.258 KB`, `Native Heap: 362.192 KB`, bateria `45%`, `35,2 °C`, USB
    conectado (`charge counter: 1.080.625`).
  - Durante a síntese: aos 15 s, `8 segmentos confirmados · 0 min 14 s de áudio
    base · Tempo de preparo confirmado: 17 s` (`TOTAL PSS: 694.538 KB`); aos
    40 s, `27 segmentos confirmados · 0 min 41 s de áudio base · Tempo de preparo
    confirmado: 45 s` (`TOTAL PSS: 708.758 KB`, `TOTAL RSS: 848.990 KB`,
    `Native Heap: 511.676 KB`, `37,0 °C`).
  - Após **Cancelar preparo e guardar progresso**: `Pausado · 28 segmentos
    confirmados · 0 min 43 s de áudio base · Tempo de preparo confirmado: 47 s` e
    queda imediata para `TOTAL PSS: 544.593 KB`.
  - Após `am force-stop br.com.voxlibris` e reabertura do diálogo: `TOTAL PSS:
    208.010 KB`, `Native Heap: 39.888 KB` e os mesmos `28 segmentos confirmados /
    47 s` preservados.
  - Após **Retomar preparo**: retomou dos 28 segmentos e avançou até `42
    segmentos confirmados · 1 min 8 s de áudio base · Tempo de preparo
    confirmado: 74 s`, com amostra `TOTAL PSS: 692.610 KB`, `Native Heap:
    507.108 KB`, `37,0 °C`, bateria `45%` sob USB (`charge counter: 1.075.875`).
    A conclusão integral completa do romance permanece como pendência explícita
    da #46, assim como consumo autônomo fora da carga USB.
- Evidências locais desta rodada em `C:/Android/issue46-update`: `build-v4.log`,
  `voxlibris-0.1.3-v4-development.apk`, `v4-resumed-playing.png`,
  `v4-first-tap-resume.log`, `v4-switch-before.png`, `v4-switch-after.png`,
  `v4-pdf-reader.png`, `v4-pdf-listen-blocked.png`, `qa46-rep-3.png`,
  `qa46-rep-4.png`, `qa46-rep-5.png`, `qa46-ch2-actual.png`,
  `qa46-onecol-p2-silent.png`, `qa46-onecol-play2.png`,
  `qa46-onecol-play4.png`, `qa46-onecol-play6.png`, `latency-all-3.log`,
  `v4-fullbook-prep.log`, `v4-listening-sequence.log`, `v4-listening-imm.log`,
  `v4-listening-imm-logcat.log`.
- Nenhuma integração online real foi executada; nenhum dado pessoal ou livro do
  acervo foi excluído ou limpo.

### Bateria física (Alex/Santa e PDF em fluxo) e bancada isolada — 29/11/2026

#### Navegação integrada em bancada isolada (`br.com.voxlibris.qa46`, Critério 1)

- Executada no S24 FE sobre `br.com.voxlibris.qa46` (`0.1.3` / `4`), preservando
  integralmente os dados e o acervo do aplicativo pessoal (`br.com.voxlibris`),
  sem acionar sugestões online:
  - Validações de erro com foco preservado: submissão vazia exibiu `"Informe o
    título para salvar."` no cadastro de livro (`c1-form-err.xml`) e `"Informe o
    nome da biblioteca para salvar."` na criação de biblioteca (`c1-b-err.xml`).
  - Cadastro sem arquivo (`Obra Sem Arquivo QA46`) com capa sintética
    (`capa-qa46.png`), avaliação do livro, criação e associação da biblioteca
    `Colecao QA46` (`c1-org-sv.xml`) e anexo posterior do PDF autoral limpo
    `clean-long-flow.pdf` (`Cópia privada · 3 KB`, 5 páginas, `Página 1 de 5 ·
    PDF em fluxo`).
  - Alternância entre temas **Noturno** e **Papel** (`qa46-noturno-home.png`,
    `qa46-noturno-reader.png`) e retomada na `Página 2 de 5 · PDF em fluxo`
    após `am force-stop` (`c1-not-home3.xml`, `c1-not-p3.xml`,
    `c1-not-reader3.xml`).

#### Backup e restauração em bancada isolada (`br.com.voxlibris.qa46`, Critério 9)

- Suíte instrumentada executada em `br.com.voxlibris.qa46.test`
  (`qa46-restore-suite.log`): `Tests run: 21, Failures: 2`. Passaram todos os 19
  testes de persistência (`RestorePersistenceTest` 4/4, `BackupPersistenceTest`
  1/1, `StoragePersistenceTest` 7/7, `LibrariesPersistenceTest` 4/4 e
  `RatingsPersistenceTest` 3/3). As 2 falhas (`RestoreUiTest` e `BackupUiTest`)
  decorreram apenas de `NoSuchMethodException: android.hardware.input.InputManager.getInstance []`
  no Espresso sobre Android 16.
- Fluxos ao vivo na UI de `br.com.voxlibris.qa46`:
  - Exportação protegida com documentos e sem documentos.
  - Recusa de senha incorreta sem sobrescrita (`"Backup inválido ou incompatível.
    Confira a senha, a integridade e o espaço disponível. Os dados atuais não
    foram substituídos."`, `q9r-wrongb.xml`) e cancelamento antes da
    substituição (`"Manter dados atuais"`, `q9-with-dlg.png`).
  - Restauração do backup sem documentos após limpeza do armazenamento local de
    documentos sinalizou explicitamente `"Backup validado: 4 livro(s), 0
    documento(s) disponíveis e 4 ausente(s)."` (`q9-miss-dlg.png`,
    `q9-miss-wait-0.xml`).
  - Restauração completa com documentos confirmou `"Backup validado: 4
    livro(s), 4 documento(s) disponíveis e 0 ausente(s)."` (`q9-with-wait-0.xml`,
    `q9-rewith-dlg.png`, `q9-rewith-done.png`), reextraindo os 4 arquivos locais
    e restaurando tema `Noturno`, bibliotecas e metadados.

#### Leitura offline sem voz/modelo e troca cruzada em modo avião (`br.com.voxlibris.qa46`, Critério 2)

- Com `voice-resources` ausente e `airplane_mode_on = 1`, a leitura visual e a
  paginação permaneceram intactas em EPUB (`Corpus EPUB QA46`) e PDF (`Obra Sem
  Arquivo QA46`, `clean-long-flow.pdf`), e os botões `Ouvir EPUB` e `Ouvir PDF`
  bloquearam sem falha exibindo `"Leitura visual · ponto de áudio preservado"` e
  `"Obtenha os recursos em Perfil → Vozes offline para ouvir. A leitura visual
  continua disponível."` (`c2-nv-epub-reader.png`, `c2-nv-epub-ouvir.png`,
  `c2-nv-pdf-reader.png`, `c2-nv-pdf-ouvir.png`).
- Com recursos restaurados e `airplane_mode_on = 1` ativo, a troca cruzada entre
  EPUB (`Dom Casmurro QA Bluetooth`, `CAPÍTULO III – A denúncia`) e PDF (`Obra
  Sem Arquivo QA46`, `Página 4 de 5 · PDF em fluxo`) seguida de `am force-stop`
  preservou o ponto individual de cada livro (`c2sw-epub-preserved.png`,
  `c2sw-pdf-preserved.png`). Modo avião desativado ao fim da checagem.

#### Latências e avaliação auditiva — Alex, Santa, Dora e PDF em fluxo (Critérios 3, 6 e 7)

- Em `br.com.voxlibris` `0.1.3 (4)` (`Dom Casmurro - QA46 EPUB`), medidas as
  latências do toque ao pipeline (`AudioTrack setVolume` / `AudioPlayerStateMonitor
  state:started`) no mesmo aparelho com saída Bluetooth A2DP:
  - **Alex** (`CAPÍTULO III – A denúncia · Alex` preparado: `63 segmentos
    confirmados · 3 min 36 s de áudio base`, `Tempo de preparo confirmado: 237 s`):
    - **Preparado (`CAPÍTULO III`, meta ≤ 1 s):** toque `13:21:53.954` →
      `AudioTrack setVolume` `13:21:54.207` = **253 ms (0,25 s)** (`state:started`
      `13:21:54.211` = 257 ms, `latency-alex-prep3.log`).
    - **Motor carregado (meta ≤ 3 s):** toque `13:13:47.138` → `AudioTrack
      setVolume` `13:13:48.306` = **1.168 ms (1,17 s)** (`state:started`
      `13:13:48.311` = 1.173 ms, `latency-alex.log`).
    - **Motor descarregado (meta ≤ 5 s):** na 1.ª tentativa logo após preparo no
      `CAPÍTULO III`, toque `13:13:26.023` → `AudioTrack setVolume`
      `13:13:32.351` = **6.328 ms (6,33 s)** (`latency-alex.log`, acima da meta
      de 5 s); na 2.ª tentativa após `am force-stop` no `CAPÍTULO X`, toque
      `13:28:49.089` → `AudioTrack setVolume` `13:28:51.828` = **2.739 ms
      (2,74 s)** (`latency-alex2.log`, dentro da meta).
  - **Santa** (`CAPÍTULO VIII – É tempo · Santa` preparado: `8 segmentos
    confirmados · 0 min 34 s de áudio base`, `Tempo de preparo confirmado: 41 s`):
    - **Preparado (`CAPÍTULO VIII`, meta ≤ 1 s):** toque `13:26:41.246` →
      `AudioTrack setVolume` `13:26:41.569` = **323 ms (0,32 s)** (`state:started`
      `13:26:41.574` = 328 ms, `latency-santa.log`).
    - **Motor carregado (meta ≤ 3 s):** toque `13:26:20.427` → `AudioTrack
      setVolume` `13:26:21.673` = **1.246 ms (1,25 s)** (`state:started`
      `13:26:21.678` = 1.251 ms, `latency-santa.log`).
    - **Motor descarregado (meta ≤ 5 s):** toque `13:25:58.168` → `AudioTrack
      setVolume` `13:26:01.194` = **3.026 ms (3,03 s)** (`state:started`
      `13:26:01.197` = 3.029 ms, `latency-santa.log`).
- Sequência supervisionada de escuta em saída Bluetooth A2DP:
  - **Alex** (`br.com.voxlibris`, `Dom Casmurro - QA46 EPUB`, `CAPÍTULO III`):
    `1,0×` e `0,9×` imediatos e `1,15×`, `1,5×` e `2,0×` preparados (`MediaSession`
    em `PLAYING` nas respectivas velocidades).
  - **Santa** (`br.com.voxlibris`, `Dom Casmurro - QA46 EPUB`, `CAPÍTULO VII`
    imediato `1,0×`/`0,9×` e `CAPÍTULO VIII` preparado `1,15×`/`1,5×`/`2,0×`).
  - **PDF limpo em fluxo extenso** (`clean-long-flow.pdf` em
    `br.com.voxlibris.qa46`): leitura sequencial contínua em `1,0×` da `Página 1
    de 5 · PDF em fluxo` até `Página 2 de 5 · PDF em fluxo`, com destaque por
    sentença e transição automática de página (`pdf4-playing.png`).
- **Retorno humano do responsável:** **"Tudo aprovado, Alex, Santa, o PDF limpo em
  fluxo e também Dora."**
- Ao final da sessão, o aplicativo pessoal (`br.com.voxlibris`) foi devolvido à
  voz padrão **Dora · 1,0×**, sem exclusão ou limpeza de dados pessoais nem
  execução de integração online.
- Evidências locais desta rodada em `C:/Android/issue46-update`: `latency-alex.log`,
  `latency-alex-prep.log`, `latency-alex-prep3.log`, `latency-alex2.log`,
  `latency-santa.log`, `capa-qa46.png`, `clean-long-flow.pdf`,
  `qa46-noturno-home.png`, `qa46-noturno-reader.png`, `qa46-restore-suite.log`,
  `q9-with-dlg.png`, `q9-with-done.png`, `q9-nodocs-dlg.png`,
  `q9-nodocs-done.png`, `q9-nodocs-book.png`, `q9-rewith-dlg.png`,
  `q9-rewith-done.png`, `q9-miss-dlg.png`, `q9-miss-book.png`,
  `q9-extract-dlg.png`, `c2-nv-epub-reader.png`, `c2-nv-epub-ouvir.png`,
  `c2-nv-pdf-reader.png`, `c2-nv-pdf-ouvir.png`, `c2sw-epub-preserved.png`,
  `c2sw-pdf-preserved.png`, `pdf4-playing.png`.

### Falta física de espaço em emulador isolado — 29/11/2026

- Executada exclusivamente no emulador isolado `VoxLibris_API_36` (Android 16,
  `-no-snapshot-save`), com `br.com.voxlibris.qa46` e `voice-resources`
  instalados (`401,2 MB`), sem preencher nem alterar o armazenamento do S24 FE:
  - Linha de base antes do preenchimento: `/data/user/0` com `4.421.272 KB`
    livres (`26%` usados). Cadastrado `DomCasmurroEmu` com
    `dom_casmurro_assis.epub` (`628 KB`), preparado `1 segmento confirmado · 0
    min 1 s de áudio base` (`5 minutos a partir do ponto · Alex`, `Tempo de
    preparo confirmado: 5 s`) e exportado backup protegido (`633.856 bytes`,
    `PBKDF2: 600000 iterações em 3061 ms`).
  - **Restauração sob falta de espaço:** após preenchimento da partição virtual
    (`/data/local/tmp/fill.bin`, `4.317 MB`) deixando `692 KB` livres em
    `/data/user/0`, a tentativa de `Inspecionar backup sem substituir` sobre o
    backup de `633.856 bytes` falhou com preservação dos dados e mensagem
    explícita: `"Backup inválido ou incompatível. Confira a senha, a integridade
    e o espaço disponível. Os dados atuais não foram substituídos."`
    (`emu-oos-restore.png`, `emu-oos-res.xml`).
  - **Preparo de áudio sob falta de espaço:** após preenchimento adicional
    (`/data/local/tmp/fill2.bin`), o acionamento de `Retomar preparo` manteve o
    registro existente e exibiu `"Interrompido · 1 segmentos confirmados · 0 min
    1 s de áudio base"` e `"Falta espaço para preparar áudio. Libere espaço e
    retome; documentos, dados e segmentos confirmados foram preservados."`
    (`emu-oos-prep.png`, `emu-oos-pr-after.xml`).
  - **Recuperação após liberação de espaço:** removidos `fill.bin` e
    `fill2.bin` (`4.434.200 KB` livres em `/data/user/0`), o toque em `Retomar
    preparo` retomou do segmento preservado e avançou para `Preparando · 9
    segmentos confirmados · 0 min 14 s de áudio base` (`Tempo de preparo
    confirmado: 18 s`, `emu-rec-prep.png`, `emu-rec-pr1.xml`).
- Evidências locais em `C:/Android/issue46-update`: `emu-oos-restore.png`,
  `emu-oos-res.xml`, `emu-oos-prep.png`, `emu-oos-pr-after.xml`,
  `emu-rec-prep.png`, `emu-rec-pr1.xml`. Emulador encerrado ao final.

### Preparo integral completo fora do USB (`ObraRepQA46`, Critério 4) — 29/11/2026

- Executado no S24 FE em `br.com.voxlibris.qa46` (preservando integralmente o
  acervo pessoal de `br.com.voxlibris`), utilizando o EPUB autoral
  representativo de 4 capítulos `rep-book-qa46.epub` (`3.627 bytes`, título
  `ObraRepQA46`, voz **Dora**):
  - **Linha de base antes da desconexão USB:** bateria `53%`, `charge counter:
    1.258.750 µAh`, `32,3 °C`, `TOTAL PSS: 226.263 KB`, `TOTAL RSS: 372.882 KB`,
    `Native Heap: 36.892 KB`.
  - **Janela fora do cabo USB (`ACTION_POWER_DISCONNECTED` às `15:32:08` →
    `ACTION_POWER_CONNECTED` às `15:44:32`, 12 min 25 s sem carga USB):**
    - No momento da desconexão (`15:32:08`): `level: 53%`, `cc: 1.261.125 µAh`,
      `32,1 °C`.
    - Durante a síntese (`status: 3`, descarregando): temperatura subiu de
      `32,1 °C` até pico de `37,3 °C` (`current_avg` observado até
      `-1.754.687 µA`).
    - Na reconexão após conclusão (`15:44:33`): `level: 48%` (`-5 p.p.`), `cc:
      1.149.500 µAh` (`-111.625 µAh`), `37,3 °C` (`+5,2 °C`).
  - **Conclusão do preparo e memória pós-preparo:** diálogo `Preparar áudio
    offline` confirmou `Livro inteiro · Dora` / `Pronto · 76 segmentos
    confirmados · 9 min 26 s de áudio base` / `Tempo de preparo confirmado:
    682 s` (`rep-done-dlg.png`, `rep-done-dlg.xml`); `dumpsys meminfo
    br.com.voxlibris.qa46` registrou `TOTAL PSS: 265.870 KB`, `TOTAL RSS:
    375.269 KB`, `Native Heap: 57.064 KB` e `TOTAL SWAP PSS: 29.190 KB`.
- Evidências locais em `C:/Android/issue46-update`: `rep-book-qa46.epub`,
  `rep-fullbook-battery.txt`, `rep-done.png`, `rep-done-dlg.png`,
  `rep-done-dlg.xml`.

### Controles Bluetooth e áudio em segundo plano (Critério 5) — 29/11/2026

- Executado no S24 FE em `br.com.voxlibris` `0.1.3 (4)` sobre `Dom Casmurro -
  QA46 EPUB` com **Dora** e saída Bluetooth A2DP (`xx:xx:xx:xx:b8:f6`), sem
  alterar o acervo pessoal nem executar integração online:
  - Início da reprodução em `15:55:12.856` (`MediaSession`
    `br.com.voxlibris/androidx.media3.session.id./128`, `PLAYING(3)`,
    `speed=1.0`, `AudioTrack` em `USAGE_MEDIA` / `CONTENT_TYPE_SPEECH`,
    `AvrcpTargetService: setA2dpAudioState : 10`).
  - Durante o ensaio físico pelo usuário fora do cabo USB (`15:55`–`16:00`), o
    `logcat` (`c5-full-1555.log`) registrou alternâncias `PAUSED(2)` ↔
    `PLAYING(3)` preservando o ponto (`15:56:02.380` `PAUSED` em `1097 ms` →
    `15:56:02.438` `PLAYING` em `1097 ms`; `15:56:09.826` `PAUSED` em `979 ms`;
    retomada e avanço contínuo entre `15:56:52` e `15:58:02` em `speed=0.9`;
    pausa final em `15:58:03.031` em `5289 ms` com `setA2dpAudioState : 11`).
  - Janela fora do USB: bateria `49%` (`1.168.500 µAh`, `34,8 °C`) às
    `15:55:49` → `47%` (`1.135.250 µAh`, `35,3 °C`) na reconexão às `16:00:06`.
  - **Retorno do responsável:** **"Tudo funcionando bem."**
  - **Escuta contínua de 30 minutos e controles físicos no carro:** realizados e
    aprovados por ateste explícito do responsável em `br.com.voxlibris`
    `0.1.3 (4)` durante condução (sem captura ADB durante o trajeto), encerrando
    o Critério 5.
- Evidências locais em `C:/Android/issue46-update`: `c5-events.log`,
  `c5-full-1555.log`, `c5-after.png`, `c5-after.xml`.

### Atualização assinada definitiva e restauração em emulador Android 16 (Critério 9) — 29/11/2026

- Executada exclusivamente no emulador Android 16 isolado `VoxLibris_API_36`
  (`emulator-5554`, `-wipe-data`, sem alterar o S24 FE pessoal) com os APKs
  públicos definitivos de distribuição:
  - `voxlibris-0.1.4-vc5-release.apk` (`138.445.628 bytes`, SHA-256:
    `d9867d711b6dfcfd8a184973a1998bb451b212fa82ac33409c8ccfea1217fcf7`).
  - `voxlibris-0.1.5-vc6-release.apk` (`138.445.628 bytes`, SHA-256:
    `5d2d2123d858cb90f58598b7ae556668a247f691645c765de6ed3a479debd9de`).
- **Instalação `0.1.4 (5)` e criação de estado sintético:**
  - `PackageManager` confirmou `versionCode=5`, `versionName=0.1.4`,
    `flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]` (sem `DEBUGGABLE`) e certificado
    `signatures:[7ab98345]`.
  - Pela UI pública, criados a biblioteca `Biblioteca C9 Emu`, 2 livros (`Livro
    Com Doc C9` com EPUB sintético `corpus-1.epub` e ponto de leitura avançado
    para `Capítulo dois`, e `Livro Sem Doc C9` sem arquivo) e preferência de tema
    **Noturno**.
  - Exportado backup protegido com senha contendo documentos (`3.607 bytes`),
    seguido de inspeção sem substituição (`"Backup validado: 2 livro(s), 1
    documento(s) disponíveis e 0 ausente(s)."`) e cancelamento explícito
    (`"Manter dados atuais"`).
- **Atualização sobreposta para `0.1.5 (6)` e preservação:**
  - Executada via `adb -s emulator-5554 install -r` após encerramento do app;
    `PackageManager` confirmou `versionCode=6`, `versionName=0.1.5`,
    `flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]` e mesma assinatura
    `signatures:[7ab98345]`.
  - Após reabertura e novo `am force-stop`, foram preservados `Biblioteca C9
    Emu`, `Todos os livros · 2`, o documento EPUB (`EPUB · leitura silenciosa`),
    o ponto de leitura (`Retomar leitura` → `Livro Com Doc C9`) e o tema
    **Noturno** (`s3-epub.png`).
- **Mutação pós-atualização e restauração fiel:**
  - Adicionado um 3.º livro sintético (`Livro Extra Pos Upgrade`, levando `Acervo`
    para `Todos os livros · 3`) e alterado o tema para **Papel**
    (`s4-mutated-papel.png`).
  - Restaurado o backup exportado na `0.1.4 (5)` pela UI (prévia confirmando
    `2 livro(s), 1 documento(s) disponíveis e 0 ausente(s)` + confirmação
    explícita em `"Substituir todos os registros"`). Após `am force-stop` e
    reabertura, o acervo retornou fielmente a `Todos os livros · 2` (`Livro Com
    Doc C9` e `Livro Sem Doc C9`, sem fusão com o 3.º livro), preservando
    `Biblioteca C9 Emu` e o tema **Noturno**.
- Evidências locais em `C:/Android/issue46-c9-emu`: `s2e-epub1.png`,
  `s3-epub.png`, `s4-mutated-papel.png`, `s4-restored-noturno.png` e logs XML da
  automação.

### Integração online real (Critério 8) — 29/11/2026

- Executado no S24 FE (`RQCY4048S2F`) com o pacote isolado
  `br.com.voxlibris.qa46` compilado a partir de `master` (`7e897c1`), mantendo
  o aplicativo pessoal `br.com.voxlibris` (`0.1.3` / `4`) e seus dados
  integralmente intactos. Nenhum token, credencial, senha ou dado privado de
  conta foi extraído ou registrado.
- **Busca bibliográfica opcional (Open Library):**
  - Cadastro de livro com busca por `Dom Casmurro` / `Machado de Assis`
    retornou correspondências reais (`OL9157135M`, `OL26868909M`), exibiu a
    prévia `Revisar correspondência` (sinopse, gênero, idioma `por`, editora,
    ano `2002` e ISBN `9788525406798`), aplicou `Incorporar`, permitiu
    desligar `Sugestões online`, preservou o rascunho ao cancelar e salvou
    `Dom Casmurro` no `Acervo`.
- **SIWC (`Perfil → Conexão para IA`):**
  - Abertura da tela manteve `Sem conexão com ChatGPT` sem disparos de rede.
  - Teste de recusa no navegador retornou ao estado desconectado.
  - Login real (`VoxLibris`) exibiu `Sessão guardada neste aparelho` e o aviso
    local (`O estado é verificado localmente; não consulta saldo ou
    disponibilidade do provedor. Configuração inicial: GPT-6-Luna.`).
  - Sessão preservada após rotação (paisagem ↔ retrato) e reabertura depois de
    `am force-stop br.com.voxlibris.qa46`.
  - `Renovar acesso` concluiu com `"Acesso renovado e guardado. Nenhum pedido
    de IA foi enviado."`.
- **Conversas e interpretações da IA (1 pedido autorizado):**
  - Definido `Interesses: Romance brasileiro` em `Perfil`; aberta `Conversa 1`
    e `Preparar análise` / `Autorizar este envio` (`Destino: OpenAI via seu
    acesso SIWC · GPT-6-Luna`, `Resumo mínimo autorizado: Interesses: Romance
    brasileiro`, aviso `Sem estimativa confiável de custo para este pedido. O
    uso pode consumir seu plano ou créditos para apps conforme sua conta.`).
  - Após autorização explícita e `Enviar pedido autorizado`, retornou
    `INVALID_RESPONSE` (`"A resposta não pôde ser validada ou ficou
    incompleta. O estado anterior foi preservado. Revise outro envio se quiser
    tentar novamente."`).
- **Descobrir / Recomendações verificadas (1 pedido autorizado):**
  - Em `Descobrir → Revisar pedido → Autorizar este pedido`, exibiu o pedido
    `Sugira minhas próximas leituras`, resumo `Interesses: Romance brasileiro`,
    foco `Equilibrado`, destino `OpenAI via seu acesso SIWC · GPT-6-Luna` e
    aviso de consumo sem estimativa confiável.
  - Após autorização explícita e `Enviar pedido autorizado`, retornou
    `INVALID_RESPONSE` (`"A resposta do modelo não pôde ser validada. A lista
    anterior foi preservada e nenhum candidato incerto entrou."`).
  - Observação do responsável durante a sessão: limite de uso da conta ChatGPT
    atingido no momento do teste (além da configuração inicial `GPT-6-Luna`),
    impossibilitando respostas vivas de geração para avaliação humana de
    interpretações, confirmação bibliográfica Open Library/Wikidata pós-IA,
    adiar/recuperar, bloquear/desbloquear e incorporar (`Quero ler`).
- **Encerramento da sessão SIWC:**
  - `Revogar acesso no provedor` → diálogo `Revogar o acesso?` → `Confirmar
    revogação` confirmou `"Revogação confirmada pelo provedor e tokens locais
    apagados. Isso não comprova exclusão de pedidos anteriores no provedor."`.
  - Conferido após revogação que `Acervo` (`Todos os livros · 5`, incluindo
    `Dom Casmurro` e `Colecao QA46`) e `br.com.voxlibris` (`0.1.3` / `4`)
    permaneceram preservados.
- Evidências locais em `C:/Android/issue46-c8`: `c8-ol-results.png`,
  `c8-ol-preview2.png`, `c8-siwc-idle.png`, `c8-siwc-connected.png`,
  `c8-siwc-renewed.png`, `c8-conv-preview.png`, `c8-conv-auth.png`,
  `c8-conv-result.png`, `c8-desc-preview.png`, `c8-desc-auth.png`,
  `c8-desc-result.png`, `c8-siwc-rev-dlg.png`, `c8-siwc-revoked.png`.

### Retomada da integração online real (Critério 8) — 29/11/2026

- Branch `test/46-integracao-online` sincronizada com `master` (`a1337a9`,
  merge `b9da174`), preservando `d64cb27` e mantendo `br.com.voxlibris` (`0.1.3`
  / `4`) intacto no S24 FE. Nenhum token, credencial ou dado privado de conta
  foi registrado.
- **Diagnóstico da causa raiz de `INVALID_RESPONSE`:**
  - Com a sessão SIWC reconectada no `br.com.voxlibris.qa46`, os envios iniciais
    pós-`a1337a9` em **Conversas** e **Descobrir** repetiram
    `INVALID_RESPONSE`.
  - Um log diagnóstico temporário (não commitado, restrito a `status`,
    `contentType` e `error.code`/`error.type`) revelou `http status=200
    contentType=` (cabeçalho `Content-Type` vazio no retorno de
    `/v1/responses`), fazendo `OpenAiProfileHttp` rejeitar a resposta em
    `SiwcProfileProvider.kt` antes de ler o stream SSE.
- **Gerações vivas após tolerância temporária a `Content-Type` vazio em `HTTP 200`:**
  - Aplicada em build temporária do `br.com.voxlibris.qa46` (repositório
    revertido em seguida para manter a árvore limpa):
  - **Descobrir / Recomendações verificadas:**
    - `VoxSiwcDiag`: `http status=200 mediaType=` → `readComplete status=200
      bytes=143577`.
    - App exibiu `"Lista guardada neste aparelho para consulta offline."` com
      `3 de 5 sugestões confirmadas por Open Library e Wikidata; as demais
      ficaram fora por falta de evidência suficiente`: *Tudo é rio* — Carla
      Madeira (`Open Library · /works/OL38075794W`), *Torto Arado* — Itamar
      Vieira Junior e *Um defeito de cor* — Ana Maria Gonçalves (`Open Library ·
      /works/OL24035935W`).
    - **Avaliação humana do responsável:** *"Tudo está funcionando muito bem
      agora. As sugestões estão de acordo com a solicitação inicial. As
      informações que são trazidas também estão pertinentes para que eu tome uma
      decisão: se eu quero ler agora, não ou não recomendar essa obra."*
    - Validados ainda `Não recomendar esta obra` e `Obras bloqueadas` →
      `Desbloquear obra`.
  - **Conversas e interpretações da IA:**
    - `Análise 1` concluída ao vivo, gerando `Interpretações pendentes`
      (*"Possível interesse em romances da literatura brasileira, sem preferência
      por período ou estilo ainda definidos."*) com opções `Aceitar
      interpretação`, `Corrigir antes de incorporar` e `Recusar interpretação`,
      mantendo `Interesses: Romance brasileiro` em `Declarado por você` como
      prioritário.
- **Integração em `master`:** a correção para aceitar `Content-Type` vazio em
  `HTTP 200` no `OpenAiProfileHttp` (rejeitando apenas `Content-Type` explícito
  incompatível) foi integrada na `master` pelo PR #82 (`5fbd5a7`).
- Evidências locais em `C:/Android/issue46-c8`: `t2-res.png`, `t2-res.xml`,
  `t2-list1.png`, `t2-list1.xml`, `t2-list2.xml`, `t2-conv-chk.xml`,
  `t2-c-auth.xml`, `t2-r-conv1.xml`, `t2-v-blk.xml`.
