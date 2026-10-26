# Implementação e validação da Issue #30 — perfil do leitor

Data: 26/10/2026. Branch: `feat/30-perfil-leitor`, criada de `origin/master` na base aprovada `11d6d9fb040358a7690395a8ac43eb65ff71ab07`. Commit de implementação e alvo da revisão: `c1d07913b93e6421dda13645d7f030b00f998b55`. Referências normativas: [Issue #30](https://github.com/rhlambertucci/voxlibris/issues/30), [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24) e decisões posteriores da [consolidação #12](https://github.com/rhlambertucci/voxlibris/issues/12).

## Comportamento entregue

Perfil global único, local e disponível sem histórico, login ou questionário. Interesses, temas procurados/evitados e livros/autores de referência são textos opcionais com origem Declarado por você. Edição usa rascunho; salvar confirma a revisão; cancelar/descartar não grava; falha mantém o texto para nova tentativa. Rascunhos permanecem no ViewModel durante rotação, sem garantia após término do processo.

Bibliotecas têm contextos individuais no Acervo; Descobrir guarda um contexto separado para o próximo pedido. Nenhum desses textos altera silenciosamente o perfil. Não há geração de pedidos, conversa ou análise por IA nesta fatia. Os casos de uso de perfil não possuem dependência de provedor ou do histórico de leituras.

Declarações e inferências têm armazenamento separado. Inferências persistem campo, texto, origem e estado proposto/aceito/recusado; somente aceitas podem preencher um campo sem declaração. A declaração governa integralmente seu campo livre. Recomeçar exige confirmação e remove declarações e interpretações aceitas/pendentes em uma transação, preservando recusas, contextos, acervo/capas, coleções, avaliações, leituras e aparência. Não dispara consulta, análise ou transmissão.

Room v6 acrescenta quatro tabelas, com migração automática aditiva desde v5, esquema exportado e chave estrangeira para contexto de biblioteca. Nenhuma dependência ou permissão foi adicionada; não existe fallback destrutivo.

## Evidências automáticas

- Ambiente: Windows/PowerShell, JDK 17, Android SDK 36 e Gradle 9.1.0. Compilação Kotlin e testes direcionados executados durante os ciclos TDD, com falhas antes da implementação dos contratos e aprovação posterior.
- Suíte completa: `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest --console=plain` — aprovada. **31 testes unitários e 31 instrumentados, zero falhas/erros**. Instrumentação completa: 127,272 segundos; comando Gradle completo: 2 min 39 s.
- Após o ajuste final do texto de confirmação da exclusão de coleção e da captura do formulário, `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` — aprovado. **Lint: 0 erros, 9 avisos**. Nova execução direcionada de `ProfilesUiTest`: **OK (2 tests)**, 31,009 segundos.
- `ProfilesTest`: **5 testes** pelos casos de uso públicos com dublê de armazenamento. Edição livre sem histórico, prioridade declarada, estados de inferência, separação de contextos, biblioteca ausente, confirmação de recomeço, preservação de recusas, falhas e cancelamento.
- `ProfilesPersistenceTest`: **4 testes** em Room real em disco. Reabertura e preservação de dados, origem/estado das inferências, migração a partir do JSON v5 exportado e rollback real após SQL nas operações de salvar perfil, salvar contexto e recomeçar. As inferências são fixtures explícitas de persistência, sem simular uma integração de IA.
- `ProfilesUiTest`: **2 testes** Compose + Room isolado. Edição/revisão, restauração de estado do formulário, cancelamento/Voltar, contextos de pedido/biblioteca, cancelamento e confirmação de recomeço, falha de escrita e nova tentativa explícita. Temas Papel/Noturno e fonte 130%. O provedor bibliográfico controlado recebe zero consultas durante o fluxo.
- Emulador `medium_phone`, Android 16/API 36. Modo avião ativo, Wi-Fi e dados móveis desligados (`airplane_mode_on=1`, `wifi_on=0`, `mobile_data=0`). As capturas finais dos formulários em Papel e Noturno foram abertas e inspecionadas, incluindo teclado aberto em Noturno. Textos legíveis, campos identificados e ações alcançáveis por rolagem. Cópias locais temporárias em `%TEMP%/voxlibris-profile-paper-final.png` e `%TEMP%/voxlibris-profile-night-final.png`, fora do Git.
- `verify-process-persistence.ps1 -Serial emulator-5554 -Adb <caminho-do-adb>` — **OK (1 test)** na gravação e **OK (1 test)** na consulta em outro processo. Reexecutado sobre os APKs finais. Perfil revisado depois de recomeçar, recusa e sua origem, contextos, acervo, avaliação, leituras e coleções preservados. Banco QA separado; sem apagar dados do leitor.
- `git diff --check` e leitura UTF-8 estrita dos arquivos alterados aprovados. Nenhum caminho de protótipos ou glossário no diff.

## Standards

Revisão independente, somente leitura, do diff `11d6d9f...c1d0791`:

**Sem achados acionáveis.** Não foram identificadas violações dos padrões documentados.

- `profile/Profiles.kt`: nomes expressam os conceitos do domínio; `DeclaredPreferences` agrupa os campos relacionados e `ContextScope` distingue biblioteca de próximo pedido. A fronteira `Profiles`/`ProfileStore` segue as fronteiras existentes de `Libraries`/`LibraryStore` e `Ratings`/`RatingStore`.
- `data/RoomProfileStore.kt` e `CatalogDatabase.kt`: persistência, conversões de entidades, transações e migração aditiva seguem as convenções adjacentes e o contrato descrito em `android/README.md`.
- `ui/CatalogViewModel.kt`, `ProfileControls.kt` e `VoxLibrisApp.kt`: o acréscimo de estado, rascunhos e tratamento de resultados acompanha o padrão existente dos formulários.

Julgamentos sobre smells: os `when(scope)` em `RoomProfileStore.context`/`putContext` e as verificações de rascunhos na UI poderiam sugerir Repeated Switches, mas representam ramificações pequenas e seguem a estrutura existente; não justificam refatoração nesta fatia. A concentração de funcionalidades em `CatalogViewModel` é anterior ao diff e não constitui violação introduzida aqui.

O revisor não executou suíte concorrente. Aceite físico pendente não foi tratado como violação de código.

Total Standards: **0 achados; nenhum bloqueante identificado**.

## Spec

Revisão independente, somente leitura, do mesmo diff:

**Não foram encontrados defeitos de conformidade com a Spec.**

- Requisitos ausentes/parciais: permanece pendente o percurso físico no S24 FE exigido pela #30. A pendência está corretamente registrada no README. Os resultados automatizados não satisfazem esse aceite.
- Comportamento fora do escopo: nenhum identificado. A representação persistente de inferências propostas, aceitas e recusadas atende à preparação exigida pela #30; geração, conversa e revisão de interpretações permanecem explicitamente indisponíveis nesta fatia.
- Implementação errada de requisitos: nenhuma confirmada. As declarações ficam separadas das inferências; `ReaderProfile.effective()` aplica prioridade declarada. Contextos de biblioteca/pedido têm armazenamento próprio e não alteram o perfil global. O recomeço exige confirmação, remove declarações e interpretações aceitas/pendentes e preserva recusas, contextos e registros do acervo, coerente com #30 e com o contrato de perfil da #24.

A cobertura inspecionada distingue testes dos casos de uso públicos, Room real, migração, rollback, persistência entre processos e integração Compose. O revisor não executou suíte concorrente nem alterou arquivos. A issue não deve ser considerada concluída enquanto o aceite físico permanecer pendente.

Total Spec: **0 achados de código e 1 pendência de aceite físico; nenhum bloqueante de código identificado**.

## Pendência física e estado da entrega

Não havia Galaxy S24 FE conectado. O roteiro de aceite físico da #30 está no README: primeiro acesso offline, edição/cancelamento/rotação, reinício, contextos de duas bibliotecas e pedido, recomeço cancelado/confirmado, preservação dos registros, ausência de consultas e ambos os temas com fonte ampliada/teclado.

A implementação foi commitada localmente; a issue permanece aberta. Não houve push, criação de PR, merge ou publicação de release. Emulador, dublês e revisão estática não comprovam o percurso físico nem a conclusão integral da spec #24.

Resumo da revisão: **Standards 0; Spec 0 de código e 1 pendência física (S24 FE)**.
