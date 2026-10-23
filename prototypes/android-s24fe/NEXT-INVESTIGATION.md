# Próxima decisão proposta — execução otimizada no S24 FE

Proposta aprovada e promovida ao ticket [Investigar execução de Kokoro no S24 FE para início rápido e narração em 2×](https://github.com/rhlambertucci/voxlibris/issues/14), filho do Mapa de decisões — VoxLibris para Android. A medição anterior foi encerrada com aprovação humana; esta pesquisa não adota dependência ou arquitetura de produção.

**Título proposto:** Investigar execução de Kokoro no S24 FE para início rápido e narração em 2×

**Tipo:** `wayfinder:research`, com eventual novo protótipo físico/auditivo depois da pesquisa.

## Question

Quais combinações concretas de pacote, precisão e caminho de execução de Kokoro são candidatas a atingir primeiro áudio em até 5 s com motor descarregado / 2 s carregado e geração sustentada para reprodução 2× no S24 FE, preservando Alex como voz principal e a possibilidade de Santa/Dora?

Comparar conversões e runtimes disponíveis, suporte real a `pt-br`, identidade das vozes, segmentação com contexto, controle de velocidade, início incremental, geração antecipada com fila limitada e recuperação em ponto parcial. Identificar artefatos, versões, licenças e caminhos Android executáveis. Tratar os valores publicados por terceiros como evidência documental, não como medições no S24 FE.

A pesquisa deve propor um experimento físico pequeno, com comparação auditiva humana contra a referência já aceita. Escolha de arquitetura, aprovação da nova precisão/voz e cumprimento das metas não podem ser concluídos só por documentação.

## Contexto já medido

- Alex em Kokoro FP32/CPU, quatro threads, sustentou 30 min de referência 1,15 com conforto confirmado e sem falta de áudio registrada após ajustar a antecedência da fila.
- Início estimado de aproximadamente 16,85 s com motor carregado continua acima da meta.
- A tentativa de 2× falhou antes de dez minutos: três faltas, cerca de 28,68 s de espera, RTF mediano 0,824.
- Recuperação preservou o ponto, mas teve uma espera de aproximadamente 1,425 s para o trecho seguinte.
- As metas iniciais permanecem vigentes; não foram relaxadas para aprovar a configuração atual.

A medição foi encerrada com esses resultados positivos e negativos, liberando a investigação. O ticket de escolha de arquitetura possui bloqueio nativo pela nova pesquisa, além de suas outras dependências. Deve continuar aguardando uma rota que trate os limites, ou uma revisão explícita de requisitos pelo leitor.
