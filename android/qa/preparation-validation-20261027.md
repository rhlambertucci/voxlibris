# Validação da #39 — 27/10/2026

Base: `abfec3525093f2f8ee070b4d96df7a9affded69a` (`origin/master` ao iniciar). Worktree dedicado `feat/39-audio-preparado`; alteração local de `AGENTS.md` no checkout principal preservada.

- TDD nos casos de uso aprovados pela spec #24: primeiro teste de retomada falhou por ausência da implementação; depois passou. O teste de reprodução preparada também falhou antes da implementação dos métodos de player/sessão. Ciclos seguintes ampliaram fila, falha de confirmação, identidade e falta de áudio.
- `:app:testDebugUnitTest`: **111 testes, zero falhas, zero erros, zero ignorados**, após as correções de revisão.
- `:app:assembleDebug` e `:app:assembleDebugAndroidTest`: aprovados.
- `PreparedAudioPersistenceTest`: **3 testes aprovados** em `emulator-5554`, Android 16 API 36, `sdk_gphone64_x86_64`. Room em disco, migração v11→v12, reabertura, trigger SQL real com rollback, cauda não confirmada, Opus nominal 32 kbps pelo codificador Android e Media3 lendo intervalo não inicial de pacote. Posição parcial preservada em 1,15×/1,5×/2,0×. Origem PCM senoidal de 24 kHz; não executou Kokoro.
- `verify-prepared-audio-process.ps1`: escrita **OK (1 test)**, término do processo por `am force-stop`, leitura **OK (1 test)**. Estado RUNNING interrompido torna-se PAUSED e só retoma mediante ação; arquivo contém somente os segmentos confirmados depois da recuperação.
- Repetição final após as correções: `PreparedAudioPersistenceTest`, `NarrationPersistenceTest` e `EpubPersistenceTest` concluíram com **OK (9 tests)**, seguida de nova escrita **OK (1 test)** e leitura **OK (1 test)** pelo script entre processos. Inclui regressão das migrações/pontos/arquivos anteriores sobre o esquema v12 e o índice com capítulos por âncora.
- Medição do player no emulador: **4.542 ms** do pedido até primeiro checkpoint observado `isPlaying`. Valor bruto: [preparation-emulator-20261027.json](preparation-emulator-20261027.json). Inclui inicialização/polling; não é medição acústica e não comprova a meta de 1 s nas condições locais do S24 FE.

`:app:lintDebug` aprovado com **zero erros e 21 avisos**, após corrigir o opt-in exigido pelo Media3 e explicitar o limite API 29 do codificador. A revisão independente Standards/Spec e as correções estão em [preparation-review-20261027.md](preparation-review-20261027.md): sem violações de normas; três problemas de implementação corrigidos com regressões; aceite físico permanece pendente.

## Limites e pendências

`adb devices -l` apresentou somente o emulador; S24 FE indisponível. Não executado `PreparedAudioUiTest` opt-in de Kokoro/Compose real. O teste e o roteiro em [PREPARED-AUDIO.md](../PREPARED-AUDIO.md) registram PSS, heap nativo, bateria e tempo para o próximo ensaio. Não há medição válida de consumo ou prazo de preparo integral de livro representativo, aceite auditivo ou comprovação física da meta de latência. Esgotamento físico de espaço permanece manual; os testes comprovaram falha de gravação/rollback e recuperação.

A preparação é limitada à tela ativa e pausa ao sair; não reivindica execução ilimitada nem cria serviço. A implementação de tela apagada/Bluetooth é a #41; a interface de PDF acompanhado é a #40. Não foi aberta/fechada issue, publicado PR, feito push ou concedido aceite humano nesta execução.
