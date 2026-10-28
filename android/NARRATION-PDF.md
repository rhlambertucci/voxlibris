# Ouvir PDF em fluxo — #40

Implementa a [#40](https://github.com/rhlambertucci/voxlibris/issues/40), conforme a [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24). O PDF usa os mesmos casos de uso `ReadingSessions`, `NarrationSessions` e `PreparedAudioSessions` do EPUB, sem uma segunda sessão, migração ou dependência nova.

## Ponto, áudio e destaque

O ponto continua vinculado ao SHA-256 do arquivo e à ocorrência no texto extraído: página `pdf:N`, bloco, ordinal da sentença e intervalo UTF-16. Frases iguais são distintas. O segmento inclui essa identidade, texto, voz e configuração de síntese; aparência e velocidade do player ficam fora dela. O deslocamento parcial vem do player, em tempo de mídia, e persiste no Room existente. Uma voz/configuração incompatível exige a ação explícita de recomeçar a sentença.

O leitor oferece **Ouvir PDF**, pausa e os controles comuns de voz/velocidade. A reprodução imediata admite 0,9× e 1,0×; a preparada também admite 1,15×, 1,5× e 2,0×. Fonte/tema e notas preservam o ponto; abrir notas, páginas ou avisos pausa o áudio. Navegação visual escolhe um novo ponto sem reprodução automática. Sair da tela conserva o ponto e libera os recursos, conforme os limites da sessão atual; segundo plano prolongado pertence à sua fatia própria.

Antes de reproduzir uma sentença, a sessão aguarda a apresentação da página e da ocorrência em Compose. O realce usa a identidade da sentença audível, acompanha mudanças de página e rola até a ocorrência. Ao pausar, remove-se o realce e conserva-se a posição parcial. **O destaque pertence ao texto extraído em fluxo**, sem correspondência gráfica com a página original ou sincronização por palavra.

## Limites de extração e preparo

Os limites descritos em [READING-PDF.md](READING-PDF.md) continuam válidos. A primeira página com ausência de texto, falha de extração ou ordem suspeita bloqueia a narração nessa página e em todas as posteriores. A verificação ocorre ao iniciar, antes de cada segmento e antes da síntese antecipada. O áudio interrompe antes da página sinalizada, conserva o último ponto válido e orienta conferir a extração/original ou voltar ao livro e usar **Conferir ou substituir PDF**. Navegar visualmente além do aviso não autoriza continuar o áudio.

As anotações identificadas continuam sob demanda; texto de notas não identificado como anotação permanece no fluxo. Hifens ambíguos são preservados. As heurísticas não detectam todo erro e podem sinalizar falsos positivos: nenhum problema detectado não comprova ordem ou fidelidade. Não há OCR, reorganização universal de colunas ou promessa de suporte universal.

**Preparar áudio** e **Ouvir preparado** usam a fila, os arquivos Opus e o índice compartilhados da #39. **Página atual** seleciona a parte PDF atual. Seleções contendo páginas problemáticas são recusadas antes da síntese; pode-se preparar uma página anterior segura. Minutos/livro que incluem o trecho sinalizado continuam recusados, sem reduzir silenciosamente a seleção. A narração imediata independe da existência de um preparo. O cache de trabalho permanece no diretório histórico `audio/epub-immediate`; sua identidade inclui o documento/formato de origem, sem reutilização por texto igual.

## Verificações reproduzíveis

- `PdfNarrationSessionsTest`: casos de uso públicos com extração, armazenamento, síntese e player controlados; ponto visual/áudio, frases repetidas, deslocamento parcial, velocidade, preparo, notas/hifens e bloqueio também da antecipação.
- `PdfNarrationPersistenceTest`: PDF.js Android, corpus PDF real, arquivos privados e Room em disco; limites de uma coluna, colunas, ordem invertida, lacuna e arquivo vazio; notas/hifens, preservação do cadastro/avaliação, reabertura do ponto parcial e falha SQLite real. Síntese e player são dublês neste teste.
- `PdfNarrationUiTest`: PDF.js, Compose, Room, Opus e Media3 reais, com PCM sintético de teste e documento de identidade única. Verifica ocorrência única destacada, temas/fonte ampliada, pausa, reabertura, velocidades 1,5×/2×, transição automática de página e notas. **Não usa Kokoro e não comprova fidelidade audível ou suporte ao S24 FE.** Capturas em `files/qa/pdf-narration/` no armazenamento externo do app. Exige instalação de teste sem pedidos de preparo existentes; caso contrário é ignorado antes de alterar dados. O PCM usa a configuração do adaptador na fixture desse documento exclusivo; os arquivos/linhas de preparo de teste são removidos ao concluir, e a espera de conclusão considera somente o pedido criado.

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.*' --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=br.com.voxlibris.PdfNarrationPersistenceTest,br.com.voxlibris.PdfNarrationUiTest,br.com.voxlibris.PdfPersistenceTest' --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

Resultados e condições da execução estão em [VALIDATION-40.md](VALIDATION-40.md); a revisão por eixo está em [qa/pdf-narration-review-20261027.md](qa/pdf-narration-review-20261027.md).

## Aceite físico pendente

O S24 FE não estava conectado durante a implementação. Não há evidência nova de narração PDF com Kokoro nem aceite auditivo físico nesta fatia. No S24 FE Android 16, com recursos locais Alex disponíveis e ensaio autorizado:

1. Importar uma coluna, iniciar da segunda ocorrência repetida, ouvir e conferir a mesma sentença destacada no fluxo. Pausar no meio, voltar à leitura visual, retomar em 0,9×/1,0× e encerrar/reabrir; conferir ponto parcial e ausência de reprodução automática.
2. Mudar fonte e Papel/Noturno, navegar páginas/capítulos e abrir/fechar anotações. Conferir que apresentação e notas preservam a ocorrência e o ponto.
3. Preparar uma parte segura e ouvir em 1,15×, 1,5× e 2,0×, conferindo a sentença e a retomada parcial. Registrar saída, condições do motor/cache e limites observados.
4. Repetir o corpus de colunas, ordem invertida, hifens, lacunas e notas. Exigir aviso e parada antes do primeiro problema identificado, inclusive após tentar iniciar além dele; conferir o original e substituir o arquivo preservando cadastro, avaliação, bibliotecas e histórico.
5. Repetir leitura visual offline sem recursos de voz. Registrar separadamente falhas detectadas, casos não detectados e falsos positivos. Não extrapolar a amostra para qualquer PDF nem conceder aceite integrado de segundo plano/leitura prolongada.
