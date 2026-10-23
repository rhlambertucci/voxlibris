# Resultados parciais — S24 FE físico

Data: 23/10/2026. Experimento descartável de [Validar narração offline e reprodução em Android com 4 GB](https://github.com/rhlambertucci/voxlibris/issues/9). Esta rodada foi limitada pelo leitor ao S24 FE; não há evidência de aparelho físico de 4 GB.

## O que foi executado

APK compilado, assinatura v2 verificada e instalação USB concluída no **Samsung SM-S721B, Android 16/API 36**. `aapt dump permissions` confirmou ausência de permissão `INTERNET`. `lintDebug` terminou com zero erros e três avisos de acabamento/configuração do protótipo (ícone, tradução de texto literal e regras de extração/transferência). Não houve PR, merge ou adoção de arquitetura de produção.

Configuração: sherpa-onnx 1.13.8, Kokoro FP32, quatro threads CPU, frontend eSpeak `pt-br`, Alex/`pm_alex` ID 43, síntese 1,15 e reprodução 1×. Os vetores das três vozes escolhidas foram comparados com a referência anterior; identidade de vetores não foi usada como aprovação auditiva. APK, inputs e suas versões/hashes estão em [build-evidence.json](build-evidence.json) e [inputs.json](inputs.json).

Os [logs JSONL e o resumo](evidence/published/summary.json) são evidência primária. `session_ended` significa somente que a execução terminou; não que cumpriu sua duração ou foi aprovada.

## Dois ensaios curtos com Alex

- Motor inicialmente descarregado: **16.381 ms** até a apresentação estimada do primeiro áudio; **31,775 s** de áudio reproduzido; pico de PSS amostrado **717,9 MiB**. Duas gerações completas, zero evento de falta de áudio observado e zero erro registrado.
- Motor já carregado: **14.863 ms** até a apresentação estimada; os mesmos **31,775 s** reproduzidos; pico de PSS amostrado **843,6 MiB**. Zero evento de falta de áudio observado e zero erro registrado.

Esses tempos **não atendem às metas iniciais de 5 s/2 s nesta configuração e nestes trechos**. São estimativas de apresentação do `AudioTrack`; não medem chegada acústica ao ouvido. O primeiro trecho completo tem 484 caracteres e 26,575 s de áudio: na primeira tentativa, a carga levou aproximadamente 1,05 s e a geração desse trecho, 14,68 s. O player espera o resultado do trecho antes de o consumir. Isso localiza a maior parcela do atraso nesta tentativa, sem provar que uma mudança de divisão, callback ou precisão manterá qualidade e resolverá todos os casos.

Após ouvir os trechos no celular, o leitor respondeu: **“Ouvi e a voz continua aceitável”**. É aprovação auditiva inicial de Alex nesta configuração; não comprova ausência de toda omissão nem aprova automaticamente Santa, Dora, 2× ou conforto prolongado. A pergunta, a resposta e os limites estão em [human-observations.json](human-observations.json).

## Tentativa de sessão de 30 min, interrompida

O leitor confirmou Wi-Fi e dados móveis desligados. A consulta USB antes do ensaio retornou `wifi_on=0`, `mobile_data=0`, `airplane_mode_on=0`; o APK não tem permissão de rede. A narração foi sintetizada no aparelho. O computador só instalou, enviou comandos e leu logs.

A execução reproduziu aproximadamente **145,78 s (2 min 26 s)** e foi pausada/encerrada pelo agente porque a bateria chegou a **6% apesar do USB conectado**. O leitor decidiu carregar na tomada e avisar quando estiver pronto. O código registra a parada operacional como `reader`; esta nota documenta sua causa concreta, **bateria insuficiente para prosseguir**, não falha de áudio nem conclusão dos 30 min.

Nesta execução parcial:

- O log contém **31 amostras com tela não interativa**, confirmando geração/reprodução durante parte do período com tela apagada. A amostragem não prova 30 min nesse estado.
- Fila amostrada até **2 trechos / 40,55 s** de PCM aguardando consumo. Zero evento de falta de áudio e zero erro registrado até a interrupção.
- Pico de PSS amostrado **848,1 MiB**, RSS **900,6 MiB**. A memória cresceu entre os ensaios curtos e a execução parcial; não há duração suficiente para concluir estabilidade ou crescimento ilimitado.
- Mediana do RTF dos oito trechos gerados: aproximadamente **0,673**; máximo **0,788**. Esses números são desta condição e desta velocidade de síntese. Não validam o ajuste 2×, que usa síntese 1,00, outra carga e outro consumo de fila.
- Início estimado em **18,25 s** com motor carregado e primeiro trecho diferente dos diagnósticos. A carga baixa e as condições térmicas fazem parte deste contexto; não se atribui causalidade sem comparação.

Não foi medido consumo autônomo de bateria: o aparelho permaneceu alimentado por USB, embora descarregasse. Não se extrapola o resultado para consumo normal, para bateria carregada ou para outros aparelhos.

## Segunda tentativa e ajuste da antecedência

O leitor recarregou o S24 FE e o reconectou. Antes de reiniciar, o aparelho reportou 51% de bateria, Wi-Fi e dados móveis desligados. A tentativa `1792781316014-reference-43`, ainda com APK 0.1, teve **675,7 s** de apresentação estimada de áudio e foi encerrada após demonstrar uma **falta de áudio de 1,89 s** perto dos nove minutos. Não completou 30 min nem passou no critério de continuidade. PSS amostrado máximo: **879,8 MiB**. As ações de parada estão documentadas em [operator-actions.json](evidence/operator-actions.json).

O log permite localizar o evento: havia acabado o áudio já entregue quando o trecho 31, de 478 caracteres, ainda estava em geração. Esse trecho levou aproximadamente **23,71 s** para produzir **26,8 s** de áudio. RTF abaixo de 1, isoladamente, não evitou esvaziamento da fila. A implementação só iniciava inferência quando havia vaga na fila, deixando sem uso a antecedência que o limite de buffers já comportava.

O APK **0.2-lookahead-discardable** passou a calcular o próximo trecho mesmo com a fila cheia e aguardar vaga **depois** da inferência. Conserva dois trechos enfileirados, um em geração/aguardando vaga e um em reprodução. Não mudou modelo, precisão, voz, velocidade ou o limite de PCM. Esta é uma mudança no experimento; não adota arquitetura de produção nem resolve a latência inicial.

Uma sequência de cinco trechos reais (`continuity-probe`: parágrafo diagnóstico agrupado e trechos 28–31 do corpus sustentado) exerceu o padrão de trechos curtos antes da inferência longa. No S24 FE, a versão 0.2 apresentou **87,825 s**, terminou por `corpus_finished` e registrou **zero evento de falta de áudio**. PSS amostrado máximo: **691,4 MiB**. O primeiro áudio continuou lento, estimado em **18,22 s** com carga do motor; a meta de início não foi considerada atendida.

## Sessão completa de 30 min — versão 0.2

A execução `1792782357462-reference-43` terminou automaticamente por **duration_reached**, com **43.200.000 frames / 1.800 s de apresentação estimada de áudio**, **zero evento de falta de áudio**, **zero tempo de alimentação esgotada observado** e nenhum erro registrado. A fila amostrada não excedeu dois trechos. O primeiro áudio foi estimado em **16,85 s** com motor já carregado, ainda acima da meta de 2 s.

Wi-Fi e dados móveis estavam desligados nos registros do aparelho antes/depois; o APK não tem permissão INTERNET. Foram observados aproximadamente **1.666,54 s (27 min 46 s)** de tela não interativa entre amostras adjacentes. Houve períodos com tela acesa, inclusive no fim: o resultado comprova 30 min totais de narração e operação prolongada com tela apagada, não 30 min integralmente com tela apagada.

Pico de PSS amostrado: **966,4 MiB**; RSS: **1.032,1 MiB**. Mediana de PSS no primeiro minuto: **849,4 MiB**; no último minuto: **951,2 MiB**. A medição registra crescimento entre início e fim; não se declara ausência de crescimento ilimitado ou estabilidade em sessões de horas. RTF mediano dos trechos: **0,817**; máximo **0,941**. O controle de fila evitou o evento de esgotamento observado na versão anterior nesta repetição de 30 min, mas isso não garante todos os textos possíveis.

A bateria variou de aproximadamente **47% para 39% com USB conectado**, condição que não mede consumo autônomo normal. Temperatura de bateria e alimentação estão nos logs; não são medições diretas de temperatura da CPU nem de energia.

Após a sessão, o leitor confirmou: **“Ouvi toda e continuou confortável”**. Esse parecer confirma audição integral e conforto de Alex durante os 30 min no S24 FE; não aprova outras vozes, o ajuste 2×, todos os livros nem conforto de uma hora. O registro canônico está em [human-observations.json](human-observations.json).

## Tentativa em 2× — não sustentou continuidade

A sessão `1792784207713-fast-43`, com a mesma versão 0.2 e Alex, usou **síntese 1,00 e reprodução 2×**. Não multiplicou 2× pela síntese 1,15. Estava configurada para dez minutos, mas foi encerrada pelo agente após violar o critério de ausência de falta de áudio.

Antes da parada houve **3 eventos de falta de áudio**, aproximadamente **28,68 s de alimentação esgotada observada** e **48,03 s de apresentação efetiva estimada de áudio**. Não completou os dez minutos. O primeiro áudio foi estimado em **20,22 s**; PSS amostrado máximo **943,7 MiB**. Os quatro trechos concluídos antes da parada tiveram RTF mediano **0,824** e máximo **0,841**, enquanto reprodução 2× exigiria geração sustentada abaixo de 0,5 com margem. Não foi registrado erro/crash: o problema observado foi geração insuficiente para o consumo acelerado, nesta configuração.

Essa evidência reprova a continuidade em 2× da **configuração FP32/CPU com quatro threads testada**, não todas as possibilidades de Kokoro no Android nem a preferência do leitor por ter 2× como opção. Otimizações, outra precisão ou outro caminho de execução precisam de testes próprios e nova conferência auditiva. Não se adotou uma alternativa nem se reduziu silenciosamente o requisito.

## Carro, desconexão e ligação

O leitor realizou os cenários no carro parado e confirmou: **“Som e controles funcionaram”**, **“Tudo ocorreu como esperado”** na desconexão/reconexão e **“Funcionou como esperado”** na ligação. Quando solicitado a distinguir pausa automática de pausa manual prévia, esclareceu: **“Estava tocando e parou sozinha nos dois”**. As perguntas e respostas integrais estão em [human-observations.json](human-observations.json).

A sessão coletada `1792784721358-reference-43` registra Alex, referência 1,15, saída tipo **8/A2DP**, comandos de mídia, perda de foco e retomadas. A primeira saída foi tipo **25/REMOTE_SUBMIX**, seguida de A2DP; os tipos foram conferidos na [API oficial AudioDeviceInfo](https://developer.android.com/reference/android/media/AudioDeviceInfo#TYPE_BLUETOOTH_A2DP) e no SDK local. O registro identifica as rotas vistas pelo aplicativo, sem deduzir o percurso físico completo a partir da primeira rota virtual.

Os eventos não isolam a causa física de cada pausa nem distinguem todos os comandos humanos dos automáticos do carro/sistema. Portanto, a saída percebida no carro, a ausência de som indevido no telefone, a ausência de autoplay e o ponto após ligação são **confirmações do leitor**, corroboradas parcialmente pelos eventos de mídia/foco. Modelo do carro/sistema de som não informado; sem generalização a outros veículos.

O agente encerrou a sessão, que estava pausada, para iniciar a verificação de recuperação. Foi uma sessão funcional parcial, não outro ensaio contínuo de 30 min.

A coleta também preservou a sessão anterior `1792784401074-reference-43`, com **30,72 s** de áudio apresentado, saída tipo 2 e pausas/comandos de mídia. Ela faz parte do contexto temporal do teste e não é usada isoladamente como comprovação de Bluetooth. As duas sessões ficam no índice de evidências, sem atribuir artificialmente cada evento a uma ação física específica.

## Recuperação após morte do processo

`recovery_probe.py` encerrou somente o processo do protótipo e reabriu a Activity. Os valores persistidos permaneceram iguais antes do encerramento, depois dele e após reabrir: modo `reference`, Alex ID 43, trecho **1**, deslocamento **303408 frames / 12,642 s**. O PID mudou e a reabertura não criou sessão de narração; a execução começou depois do comando explícito de retomada.

A sessão de recuperação `1792785312896-reference-43` registrou `restore=true`, regenerou primeiro o trecho **1** e apresentou **253992 frames**, exatamente o restante entre os **557400 frames** do trecho regenerado e o deslocamento salvo **303408**. O leitor confirmou **“Retomou do ponto esperado”**. Relatório técnico em [recovery-report.json](evidence/published/recovery-report.json).

O log também registrou **uma falta de alimentação de aproximadamente 1,425 s** após os **10,583 s** restantes do primeiro trecho, antes de a tentativa ser pausada/encerrada. O ponto foi preservado; a continuidade depois de retomar no meio de um trecho ainda exige melhoria. Esta evidência fica separada do ensaio contínuo de 30 min, que teve zero evento desse tipo.

## O que continua pendente

- O ensaio contínuo de 30 min foi concluído e aceito na audição pelo leitor. Um eventual requisito estrito de 30 min integralmente com tela apagada precisaria de outra execução: esta teve aproximadamente 27 min 46 s observados nesse estado.
- Dez minutos contínuos em 2× não foram atingidos; a tentativa já falhou no critério de continuidade antes dessa duração. Investigar como sustentar o ajuste, com qualidade e recursos aceitáveis.
- Investigar opções para diminuir a latência inicial sem perder fidelidade/contexto e sem alterar a referência auditiva silenciosamente. As metas ainda não foram atingidas.
- Avaliar Santa e Dora no Android quando necessário, além do conforto prolongado e da compreensão em 2×.
- Os cenários do carro, ligação, desconexão/reconexão e recuperação do ponto foram realizados e confirmados pelo leitor, com os limites de telemetria descritos acima.
- Melhorar a alimentação após retomar no meio de um trecho; o ponto correto, por si, não garante ausência de espera pelo áudio seguinte.
- Determinar posteriormente como o requisito global de 4 GB será tratado; ele não foi comprovado nem removido do mapa.

A medição foi encerrada com [aprovação explícita e resolução registrada](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311). Os limites acima continuam requisitos a tratar na [investigação de execução otimizada](https://github.com/rhlambertucci/voxlibris/issues/14), pré-requisito nativo da escolha de arquitetura. O encerramento desta medição não aprova a configuração atual como solução final nem relaxa as metas.
