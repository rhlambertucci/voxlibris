# Revisão da #40 — 27/10/2026

Base: `2f7f956e415fa7aaffd0335c0eba55760ea7ae2f`. Commit inicial revisado: `5abc89fe8ac88d87e1a443b9bfef9190356555e8`. Revisões independentes em paralelo de padrões e spec, conforme a skill `code-review`. Correções abaixo aplicadas pelo agente responsável após avaliar os achados.

## Standards

1. **P1 — fila de preparo compartilhada no teste.** A síntese controlada do `PdfNarrationUiTest` poderia processar pedidos `QUEUED` de outros livros, pois a fila é global. **Corrigido:** o teste verifica se há qualquer pedido existente e é ignorado antes de modificar dados quando a fila não está vazia. O documento usa bytes exclusivos; a limpeza remove apenas seu livro, documento e preparo e restaura as preferências.
2. **P2 — espera por qualquer preparo concluído.** Um pedido anterior `COMPLETE` poderia satisfazer a espera. **Corrigido:** captura-se o identificador retornado por `prepare` e aguarda-se a conclusão desse pedido específico.

Nenhum smell material da baseline de Fowler foi identificado. Total: dois achados, ambos corrigidos; nenhum achado de padrões permanece aberto. As correções foram conferidas pelo agente responsável, sem uma segunda revisão delegada.

## Spec

Nenhum defeito substancial de implementação ou expansão indevida confirmado. O PDF reutiliza sessão, controles e preparo; a parada ocorre ao iniciar, antes de cada segmento e antes da síntese antecipada. A apresentação aguarda a ocorrência específica, sem busca por texto repetido.

**Um requisito de evidência permanece parcial:** “Verificar áudio e destaque reais no S24 FE, com pausa/retomada e mudanças de velocidade”. O aparelho não estava conectado; PCM sintético e emulador não comprovam Kokoro nem aceite auditivo. Essa limitação e o roteiro estão em [NARRATION-PDF.md](../NARRATION-PDF.md).

Total por eixo: Standards 2 corrigidos / 0 abertos; Spec 0 defeitos de código / 1 requisito físico pendente.

## Achado posterior — navegação de página durante narração

O leitor solicitou a correção do achado bloqueante em `PdfFlowReader.kt`: os botões **Página anterior** e **Próxima página** chamavam a navegação sem solicitar antes a pausa, permitindo conflito com a apresentação da sentença ativa. Ambos agora chamam `model.pauseNarration()` antes de `go(...)`, conforme solicitado. O teste instrumentado existente passou a acionar os dois botões durante reprodução e verificar pausa, página de destino, ausência de destaque ativo e de mensagem de erro.
