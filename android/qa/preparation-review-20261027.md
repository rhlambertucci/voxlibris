# Revisão da #39 — 27/10/2026

Skill `code-review`, dois agentes independentes, somente leitura. Ponto fixo `abfec3525093f2f8ee070b4d96df7a9affded69a`; commit revisado `54f108cd7ecd0122f82f04c81730df41a7fa50ba`. Comando `git diff abfec3525093f2f8ee070b4d96df7a9affded69a...HEAD`. Fonte normativa: #39, #24 e decisões posteriores de #12; normas: `AGENTS.md`, `docs/agents/` e documentos Android pertinentes. As correções abaixo foram feitas e verificadas pelo agente principal, sem alegação de segunda revisão independente.

## Standards

Relatório: nenhuma violação das normas documentadas. O diff usa branch/worktree da issue, preserva o checkout principal, mantém produção independente de protótipos e distingue testes controlados, integrações reais e aceite físico pendente.

Julgamento — possível **Duplicated Code**, baixo impacto: a construção do EPUB compacto em `PreparedAudioUiTest` repetia `PreparedAudioPersistenceTest`; centralizar evita divergência entre o corpus testado com PCM sintético e aquele testado com Kokoro real.

Observação adicional: `model.flush()` após `scenario.close()` no teste opt-in podia concorrer com o fechamento assíncrono do banco em `onCleared`.

Tratamento: corpus extraído para `PreparationFixtures.kt`; flush ocorre na Main antes de fechar a Activity. Não há nova fachada de negócio ou alteração de seam de testes.

**Total original: 0 violações documentadas; 1 heurística de duplicação, tratada.**

## Spec

Relatório original:

- **P2 — pedido pode ficar parado na fila.** Se `prepare()`/`resume()` grava depois da leitura de fila vazia e antes do último `refresh()`, o worker ainda ativo impede iniciar outro. Contraria “preparar unidades selecionadas com progresso [...] e retomada” e cobertura de “fila”.
- **P2 — falha de preferência pode encerrar o aplicativo.** `changeSpeed()` gravava preferência sem tratar falha Room, deixando `SQLiteFullException` escapar na interface. Contraria “Falta de espaço interrompe a operação com aviso e preserva os dados existentes”.
- **P2 — capítulo funciona somente por XHTML.** “Capítulo atual” selecionava o recurso inteiro e não as âncoras do sumário. A promessa “preparar minutos, capítulos ou livro inteiro” ficava parcial.
- **Aceite físico pendente, corretamente documentado.** S24 FE, meta local de até 1 s, preparo integral representativo e memória/bateria não demonstrados; emulador registrou 4.542 ms com PCM sintético. Sem expansão relevante de escopo.

Tratamento:

- Worker tem transferência de responsabilidade na conclusão, serializada com novos comandos. Não bloqueia `cancelAndJoin` nem retoma automaticamente trabalho cancelado. Regressão controla a leitura final da fila e insere um pedido durante sua conclusão: falhou antes, passou após a correção.
- Falha ao salvar preferência produz mensagem acionável; velocidade ajustada e ponto continuam coerentes. Comandos da interface também tratam falha de reprodução. Regressão provoca falha de persistência durante mudança para 2,0× e confere o ponto parcial: falhou antes, passou depois.
- `EpubIndex` acrescenta limites de capítulo pelas âncoras do sumário EPUB 3 e NCX. Seleção usa o capítulo que contém a ocorrência atual, sem alterar sentenças, seletores ou pontos existentes. Partes sem âncora usam o recurso. Regressão com três capítulos no mesmo XHTML confirma que só os dois trechos do capítulo intermediário são preparados; versão EPUB 3 falhou antes e passou depois, e variante NCX também passou.
- Rótulos de velocidade indicam o modo efetivamente usado; erros de criação do pedido aparecem também no diálogo de preparo.

**Total original: 3 problemas de implementação corrigidos; 1 pendência de validação física.** O maior risco do eixo, pedido perdido na fila, está coberto por regressão determinística. O aceite no S24 FE continua pendente e não foi substituído por dublês ou pelo emulador.
