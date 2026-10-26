# Validação da Issue #28 — avaliações

Data: 26/10/2026. Branch: `feat/28-avaliacao-livros`, criada da base aprovada `a8db3426ae10f62feeee01ff6b385d20af29295e`. Implementação: `3c1ce1a` (`feat: add revisable book ratings (#28)`). Referências normativas: [Issue #28](https://github.com/rhlambertucci/voxlibris/issues/28) e [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24).

## Comportamento entregue

Avaliação atual por obra com narrativa, fluidez, ideia e impacto opcionais, notas de 0 a 10 em passos de 0,5 e comentário pessoal. A média usa somente notas preenchidas, pesos iguais, uma casa decimal e empate para cima. Zero participa; ausência de todas as notas mostra Sem avaliação. A média e a contagem são derivadas e não editáveis.

O formulário apresenta a situação atual da leitura e permite avaliar sem concluir. Alteração e remoção de notas atualizam a prévia imediatamente. O leitor confirma o salvamento da revisão; cancelar ou descartar não escreve. O rascunho permanece no ViewModel durante rotação e falhas de gravação, sem promessa de recuperação após encerramento do processo.

A avaliação tem chave primária/estrangeira no ID da obra, sem identidade de biblioteca, edição ou releitura. A migração Room v3→v4 acrescenta somente a tabela `ratings`, sem avaliações presumidas ou migração destrutiva. Não foram adicionadas dependências, permissões, chamadas de rede ou integração com IA.

## Evidências automáticas

- JDK 17, Android SDK 36 e Gradle 9.1.0. Comando a partir de `android/`: `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` — aprovado.
- Suíte unitária completa: **22 testes, zero falhas** (7 de acervo, 5 de bibliotecas, 5 de leituras e 5 de avaliações). Os testes de avaliação usam os casos de uso públicos com dublê de armazenamento. Cobrem exemplos normativos, zero/vazio, revisão/remoção, comentário, limites/passos, livro ausente, falha e cancelamento.
- Testes focados executados durante o desenvolvimento: `RatingsTest`, `RatingsPersistenceTest` e `RatingsUiTest`. Houve falhas esperadas antes da implementação dos contratos, da validação e da interface, seguidas de aprovação.
- Lint: **0 erros e 9 avisos**. APKs de aplicativo e instrumentação gerados. Não houve atualização de dependências nesta fatia.
- Suíte Android completa final no emulador `medium_phone`, Android 16/API 36, sem Wi-Fi/dados móveis: `adb shell am instrument -w br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner` — **OK (18 tests)**, 98,272 segundos. Foram instalados os dois APKs gerados, com `install -r`.
- `RatingsPersistenceTest`: Room real em disco, revisão em Lendo/Concluído/Abandonado, preservação entre coleções, correção de edição e releitura, reabertura, zero/remoção, rollback após SQL e migração do esquema v3 com preservação de metadados/capa/tema/coleções/histórico.
- `RatingsUiTest`: Compose com Room isolado, temas Papel/Noturno e fonte 130%; cadastro, revisão, média imediata, vírgula decimal, nota inválida, descarte, zero e remoção. As capturas `avaliacao-papel-salva.png` e `avaliacao-noturno-revista.png` foram abertas e inspecionadas, com conteúdo legível e controles acessíveis por rolagem. Cópias locais em `.impeccable/review/issue-28/qa/`, fora do Git.
- `verify-process-persistence.ps1 -Serial emulator-5554 -Adb <caminho-do-adb>`: duas instrumentações separadas por encerramento do processo — **OK (1 test)** na gravação e **OK (1 test)** na consulta. A avaliação revista, comentário, média 8,3 e contador 2/4 foram preservados junto a leituras e coleções. Banco QA próprio, removido após a consulta.
- `git diff --check` aprovado. Textos alterados conferidos como UTF-8 estrito. Nenhum caminho protegido de protótipos ou glossário entrou no diff.

## Standards

Revisão independente estática do diff `a8db342...3c1ce1a`: **zero achados fundamentados**. A mudança preserva as fronteiras documentadas: ViewModel usa `Ratings`, persistência fica em `RatingStore`/Room e testes de regras observam casos de uso públicos. Migração aditiva, esquemas anteriores preservados e nenhum fallback destrutivo. Nenhum smell do baseline justificou refatoração nesta fatia. O revisor não reexecutou builds ou instrumentação.

Total Standards: **0; nenhum bloqueante**.

## Spec

Revisão independente estática do mesmo diff: **zero achados de código fundamentados**. A fatia atende critérios opcionais, limites/passos, comentário, média/contador derivados, arredondamento, zero/vazio e prévia. A chave exclusiva da obra preserva avaliação entre coleções, edições e releituras. A situação é apresentada sem exigir conclusão. Casos de uso, Room, migração, rollback, reabertura e processos são coberturas distintas. Sem escrita de IA ou ampliação indevida de escopo.

O revisor destacou a limitação de aceite: “demonstrar cadastro/revisão da avaliação no S24 FE” continua pendente. Emulador não substitui essa demonstração. A pendência impede declarar aceite físico completo, mas não demonstra defeito de código.

Total Spec: **0 achados; nenhum bloqueante de código identificado**.

## Pendência física

Não havia Galaxy S24 FE conectado nesta execução. O roteiro de cadastro/revisão, persistência, bibliotecas/releituras, temas e fonte ampliada está em `README.md`, na seção de aceite físico da #28. Não foi alegado aceite humano, demonstração no aparelho nem conclusão integral da spec. A Issue permanece aberta; não houve push, PR, merge ou publicação de release.
