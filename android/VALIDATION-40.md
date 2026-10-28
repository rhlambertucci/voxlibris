# Validação da #40 — 27/10/2026

Escopo: narração PDF em fluxo com sessão compartilhada, limites de extração e destaque por sentença. Base `2f7f956`; implementação inicial `5abc89f`; correções da revisão no commit seguinte. Sem alteração de schema Room, dependências ou protótipos.

## Casos de uso e análise estática

- TDD em `PdfNarrationSessionsTest`: falha inicial por bloqueio de formato PDF; após permitir o formato, falha para antecipação além da página problemática; ambas passaram após implementação. Os quatro testes verificam retomada parcial/ocorrências repetidas, limites, preparo/velocidade e notas/hifens/ordem.
- Suíte JVM completa: **115 testes, zero falhas e zero ignorados**.
- `:app:lintDebug`: **zero erros, 21 avisos**. Os avisos estão em arquivos não alterados de produção (versões de dependências/alvo, backup, ícone/vetor, espaço e extensão KTX).
- APK de produção e APK de testes compilados com JDK 17 / SDK 36.
- Revisão independente: dois achados de isolamento/espera do teste corrigidos; nenhum defeito de código confirmado no eixo da spec. [Relatório por eixo](qa/pdf-narration-review-20261027.md).

## Android real no emulador

Dispositivo `emulator-5554`, modelo `sdk_gphone64_x86_64`, Android 16 / API 36. A primeira tentativa por `connectedDebugAndroidTest` falhou ao anexar a instrumentação, **antes de executar testes**. Após instalar os APKs com `adb install -r`, a execução direta do runner passou: **7 testes, zero falhas**, em 76,039 s.

Classes executadas: `PdfNarrationPersistenceTest` (2), `PdfNarrationUiTest` (1) e regressões `PdfPersistenceTest` (4). A instrumentação usa:

```powershell
adb -s emulator-5554 shell am instrument -w -r -e class br.com.voxlibris.PdfNarrationPersistenceTest,br.com.voxlibris.PdfNarrationUiTest,br.com.voxlibris.PdfPersistenceTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
```

PDF.js processou os PDFs autorais reais de uma coluna, colunas intercaladas, ordem invertida, lacuna e arquivo sem texto. Room/arquivos reais confirmaram reabertura, segunda ocorrência repetida, deslocamento de mídia, preservação do cadastro/avaliação e falha SQLite real sem perda do ponto anterior. Dublês de síntese/player nesse grupo não são prova de audição.

O teste de interface usou Compose, Room, Opus e Media3 reais, com PCM senoidal sintético de 12 s por segmento. As capturas Papel e Noturno foram inspecionadas: somente a segunda ocorrência de “A mesma frase.” estava destacada, com fonte ampliada e controles acessíveis. O teste confirmou pausa, reabertura sem reprodução automática e nota sob demanda sem substituir o ponto. As capturas ficam no aparelho em `Android/data/br.com.voxlibris/files/qa/pdf-narration/`; a cópia local de verificação fica em `app/build/qa-pdf-narration/` e não é versionada.

Após as correções da revisão, a suíte JVM completa e o lint passaram novamente com os mesmos totais. O APK de testes atualizado foi reinstalado com `-r`; `PdfNarrationUiTest` passou novamente (**1 teste, zero falhas e zero ignorados**, 129,465 s), agora também verificando 1,5×/2,0× sem perder o ponto e a transição automática da página 2 para a 3 com o destaque correspondente. O teste executou com fila vazia, sem ignorar a verificação por falta de isolamento.

## Limites e aceite pendente

O S24 FE não estava conectado. **Não foram validados Kokoro/áudio real no S24 FE, fidelidade audível, latência física ou leitura prolongada.** A fixture sintética não autoriza concluir esses aceites. A reabertura de banco/Activity não é teste de encerramento abrupto de processo; esse percurso também integra o roteiro físico em [NARRATION-PDF.md](NARRATION-PDF.md).

As heurísticas de extração conservam falsos positivos/negativos; resultados do corpus não garantem suporte universal, ordem correta para todo PDF, OCR, destaque na página original ou sincronização por palavra. A #40 permanece com o requisito físico pendente.

## Correção do review — pausa antes da navegação

Os botões **Página anterior** e **Próxima página** passaram a chamar `model.pauseNarration()` antes de navegar, evitando conflito da troca manual de página com a apresentação da sentença ativa. O teste de interface foi ampliado para acionar ambos durante áudio ativo e verificar pausa, página de destino, remoção do destaque e ausência de mensagem de erro.

Após a correção: suíte JVM completa com **115 testes, zero falhas/erros/ignorados**; lint com **zero erros e 21 avisos**; compilação dos APKs aprovada. As mesmas três classes instrumentadas passaram novamente no emulador Android 16: **7 testes, zero falhas**, em 83,155 s, incluindo o percurso de navegação durante narração.
