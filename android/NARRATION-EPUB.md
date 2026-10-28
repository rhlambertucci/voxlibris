# Narração local de EPUB — #38

O documento registra a fatia imediata da #38 e suas evidências. A #39 acrescenta preparo durável Opus e reprodução acelerada: [contratos e estado atual](PREPARED-AUDIO.md). A #41 acrescenta [reprodução preparada em segundo plano e controles de mídia](NARRATION-BACKGROUND.md): o imediato continua pausando ao sair da tela; ganho de foco/reconexão não retomam áudio sozinhos. As referências abaixo a preparo e segundo plano futuros descrevem o estado histórico da #38.

Fatia da [Issue #38](https://github.com/rhlambertucci/voxlibris/issues/38), subordinada à [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24). No leitor EPUB, **Ouvir EPUB** inicia síntese Sherpa/Kokoro e reprodução Media3 locais com a voz escolhida em Perfil (Alex por padrão). Pausar devolve a leitura visual no mesmo ponto. Abrir notas pausa; fechar a nota não autoriza retomada automática. Fonte e Papel/Noturno podem mudar durante o áudio. Capítulos, navegação manual e saída da tela pausam com segurança.

## Ponto compartilhado e destaque

`ReadingSessions` conserva os casos de uso de importação, abertura e ponto visual. `NarrationSessions` acrescenta ouvir, pausar, navegar e encerrar; suas fronteiras externas são `SentenceSpeech` e `SentencePlayer`. Não existe fachada universal para testes. Abrir um EPUB continua sem criar motor, sintetizar ou reproduzir, mesmo sem recursos ou com a preferência de voz ilegível.

O ponto relaciona SHA-256 do documento, recurso XHTML, bloco, sentença, seletor estrutural, intervalo UTF-16 no DOM original, localizador Readium quando disponível, identidade do segmento e `mediaOffsetMs`. A migração Room **v10→v11** acrescenta somente `mediaId` vazio e deslocamento zero; conserva pontos visuais existentes. Nenhuma migração destrutiva foi adicionada.

Cada segmento contém uma sentença e identifica sua ocorrência, inclusive frases iguais no mesmo bloco ou em capítulos diferentes. A identidade inclui texto, endereço, voz, hash do pacote Kokoro, versão Sherpa, idioma, configuração CPU, índice, formato e velocidade de síntese. Aparência e velocidade do player ficam fora dessa identidade. Um deslocamento parcial incompatível com outra voz/configuração não é reaplicado: a interface explica e oferece **Recomeçar esta sentença**, por ação explícita.

Media3 fornece o deslocamento da mídia, sem dividir o tempo global da sessão pela velocidade atual. O ponto é guardado aproximadamente a cada 200 ms, nas transições e ao pausar/sair. Término abrupto sem callbacks pode perder o intervalo desde o último checkpoint confirmado. Falha de gravação pausa a reprodução e conserva o checkpoint anterior; não se continua narrando como se o ponto tivesse sido guardado. O documento ativo é conferido antes e depois da síntese, para não iniciar áudio de um arquivo substituído durante a geração.

O destaque usa um `Range` sobre os nós originais, sem procurar a primeira ocorrência do texto ou envolver/substituir nós fonte. Retângulos vazios em uma camada fixa, sem eventos de toque, pintam os retângulos desse Range e acompanham rolagem/redimensionamento. A camada é acrescentada depois do conteúdo e não altera os deslocamentos textuais nem os ordinais dos elementos fonte. O ensaio encontrou `CSS.highlights` disponível mas sem pintura efetiva neste WebView; registrar um Range nessa API não foi aceito como prova visual. Readium mostra a sentença antes de autorizar a reprodução e acompanha as transições de recurso. Não há destaque por palavra. A correção do seletor evita tratar `Element` do jsoup como uma coleção de descendentes ao construir o endereço de um bloco com nós inline; pontos antigos incompatíveis continuam sujeitos à revisão já existente.

## Áudio imediato, velocidades e recursos

Síntese sempre em **1,0×**, português brasileiro, quatro threads CPU e recursos verificados da #37. O player aplica **0,9× ou 1,0×**. Pedir 1,15×, 1,5× ou 2,0× pausa no ponto reportado e explica a necessidade de preparo; oferece escolher explicitamente um dos modos imediatos. Não há aceleração silenciosa nem promessa de outras velocidades imediatas.

`files/audio/epub-immediate/` guarda WAVs canônicos regeneráveis com hash de integridade e identidade da configuração. Uma pequena janela conserva o segmento atual e até três anteriores; há antecipação de somente uma sentença. Um arquivo íntegro existente pode começar sem carregar o motor. Cache incompleto/corrompido é regenerado; outra identidade não reutiliza seus bytes. Os documentos, vozes e banco ficam em seus diretórios separados e nunca são apagados para liberar espaço para áudio.

Esses WAVs são uma janela de trabalho, **não o preparo durável de capítulos/livros**. O empacotamento canônico Opus nominal 32 kbps, índice de duração, progresso e retomada de preparo pertencem à fatia de preparação. A identidade e a base 1,0× desta fatia permitem essa evolução sem tratar WAV como Opus ou reaproveitar configuração incompatível. Reserva-se 64 MB antes de gerar; sentenças acima de 12.000 caracteres têm erro explícito, sem truncamento, e permitem continuar visualmente. Isso não equivale a comprovar esgotamento físico do armazenamento.

O motor permanece carregado durante a sessão para reduzir espera; sair da tela/colocar o app em segundo plano cancela a geração, guarda o ponto e libera motor/player. Pausa por foco de áudio ou desconexão não retoma automaticamente. Serviço de mídia, tela apagada e Bluetooth prolongado pertencem à fatia Android de segundo plano; esta tela não oferece esse funcionamento. Nenhuma dependência, permissão ou transmissão nova foi acrescentada. Mantêm-se as versões, hashes e licenças, incluindo eSpeak NG GPL, descritos em [VOICES.md](VOICES.md).

## Verificações reproduzíveis

- `NarrationSessionsTest`: casos de uso públicos com síntese/player controlados e documentos reais; corpus, ordem entre capítulos, ocorrências repetidas, fonte inline, retomada parcial em velocidades diferentes, velocidade indisponível, ausência de voz, interrupção, troca de configuração, ponto visual/notas/aparência e substituição do arquivo durante síntese. Esses dublês não comprovam áudio ou integração Android.
- `NarrationPersistenceTest`: Room em disco + Readium + arquivos; reabertura do ponto parcial, migração v10→v11 e falha SQL real que conserva o ponto anterior. `EpubPersistenceTest` continua verificando importação privada, substituição, reimportação e preservação do acervo.
- `EpubProcessPersistenceTest`: grava a segunda ocorrência com identidade e deslocamento parcial; o script executa escrita/leitura em processos separados, encerrando o aplicativo entre as fases e removendo o original antes da leitura.
- `EpubNarrationUiTest` opt-in: Sherpa, Media3, Readium, Compose, Room e Alex reais, com recursos já instalados. Usa uma versão compacta do corpus autoral (sem os parágrafos de enchimento e com comentário ZIP único para evitar cache de outra execução), verifica Range inline, transição automática de capítulo, pausa, nota, fonte ampliada, Papel/Noturno e recriação sem retomada automática. Restaura voz/aparência e exclui somente o livro de teste. O teste anterior de leitura silenciosa também é executado como regressão.

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.*' --console=plain
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Manter o aparelho desbloqueado; recursos da #37 já devem estar instalados.
adb -s <serial> shell am instrument -w -e narrationLive true -e class br.com.voxlibris.EpubNarrationUiTest,br.com.voxlibris.NarrationPersistenceTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
.\verify-epub-process-persistence.ps1 -Serial <serial> -Adb <adb>
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

As medições e suas condições ficam em `Android/data/br.com.voxlibris/files/qa/narration/evidence.json`; as capturas ficam na mesma pasta. O intervalo medido vai do despacho do gesto até o primeiro checkpoint observado com `Media3.isPlaying`, incluindo polling e overhead da instrumentação. É uma observação conservadora da reprodução iniciada, não uma medição acústica da saída. Não extrapolar títulos/sentenças curtas para qualquer tamanho de sentença ou livro. O segmento já gerado é distinto de um livro integralmente preparado.

Execução de **27/10/2026**, **SM-S721B / Android 16 API 36**: os oito testes de `EpubNarrationUiTest`, `NarrationPersistenceTest`, `EpubPersistenceTest` e `EpubReaderUiTest` passaram em modo avião, com `Active default network: none`; a configuração anterior de rede foi restaurada. Escrita e leitura do ponto parcial passaram também em dois processos separados pelo script. O realce inline foi verificado no Range, em seus retângulos e na pintura da captura, sem conceder aceite auditivo. Todas as condições de início medidas ficaram dentro dos limites da amostra; registro e limites em [qa/narration-s24fe-20261027.json](qa/narration-s24fe-20261027.json).

A suíte JVM completa concluiu com **101 testes, zero falhas e nenhum ignorado**. `:app:lintDebug` concluiu com **zero erros e 20 avisos**. Build do APK aprovado; revisão independente e correção da recuperação de timeout registradas em [qa/narration-review-20261027.md](qa/narration-review-20261027.md).

## Aceite humano pendente

Ouvir Alex no aplicativo final com EPUB local representativo, conferindo a mesma sentença no áudio e no destaque, inclusive repetições no mesmo bloco, inline, notas e capítulos. Pausar no meio da sentença, alternar modo/velocidade, fonte e tema, consultar nota, encerrar/reabrir e conferir continuidade sem omissões ou repetições indevidas. Registrar saída/volume, condições do motor/cache e latência para o conteúdo escolhido. Repetir sem voz para comprovar leitura visual disponível e com falha de espaço/gravação para conferir recuperação. As evidências automatizadas não concedem aceite auditivo humano, leitura prolongada ou aprovação das futuras fatias de preparo/segundo plano.
