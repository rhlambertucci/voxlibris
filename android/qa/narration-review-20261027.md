# Revisão da implementação #38 — 27/10/2026

Base: `bdca9aef3c6ebc032f1c60fc09f5ed79ef3b0d12` (master inicial). Commit revisto: `8dfdd73`. Dois revisores independentes, somente leitura, pelos eixos da skill `code-review`. Fontes: `AGENTS.md`, `docs/agents/`, documentação Android, Issue #38 e spec #24 com precedência das decisões da #12.

## Standards

Sem violações documentadas de padrões nem smells acionáveis no diff. A separação entre casos de uso, integrações Android e persistência real segue as referências do projeto.

Problema concreto separado dos padrões: **P2 — timeout de reprodução sem mensagem de recuperação.** `Media3SentencePlayer` usava `withTimeout(10000)`; o `TimeoutCancellationException` era propagado por `NarrationSessions` como cancelamento externo. Após dez segundos sem início, a sessão terminava sem explicar a falha ou oferecer próxima ação.

**Correção aplicada:** apenas o timeout próprio do adaptador usa `withTimeoutOrNull`, convertido em falha com orientação para verificar a saída e tentar Ouvir novamente, preservando o ponto. Cancelamento externo continua propagando normalmente.

## Spec

**P2, corrigido:** o mesmo timeout silencioso contrariava a spec #24: “mensagens de falha com uma próxima ação clara”. A correção descrita acima resolve o achado.

Não foram encontrados outros requisitos funcionais ausentes, implementações incorretas ou expansão indevida de escopo. A identidade do áudio considera ocorrência, conteúdo, voz e configuração; a retomada usa deslocamento reportado pelo player; fonte/tema ficam fora da identidade; velocidades indisponíveis exigem escolha explícita. Persistência real e integração Android estão separadas dos dublês. As limitações de preparo durável, segundo plano, medição acústica e aceite auditivo humano estão declaradas sem apresentá-las como comprovadas.

Totais: Standards — 0 violações, 0 smells acionáveis, 1 problema concreto P2 corrigido; Spec — 1 achado P2 corrigido, nenhuma pendência remanescente. Os dois eixos identificaram o mesmo problema, não dois defeitos distintos.

Após a correção: 101 testes JVM passaram, lint sem erros (20 avisos), APK construído e o percurso real `EpubNarrationUiTest` passou novamente offline no S24 FE. A execução anterior de oito testes Android e as duas fases em processos distintos estão preservadas no [registro de evidências](narration-s24fe-20261027.json). O aceite auditivo humano permanece pendente.
