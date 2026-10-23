# Arquitetura híbrida de geração progressiva e antecipada

**Documento:** `docs/research/hibrido-progressivo-antecipado.md`  
**Data:** 23 de outubro de 2026  
**Investigação:** [Avaliar arquitetura híbrida de geração progressiva e antecipada para narração](https://github.com/rhlambertucci/voxlibris/issues/15)  
**Insumos principais:** [relatório de execução otimizada de Kokoro no S24 FE](https://github.com/rhlambertucci/voxlibris/blob/d586323932e254890d0123124cd88f1a14f9eb45/docs/research/kokoro-s24fe-otimizado.md), [resultados físicos do S24 FE](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/RESULTS.md), [resolução da Issue #9](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311).

**Status:** pesquisa documental e proposta de validação. Este documento **não** escolhe arquitetura, **não** aprova nova precisão, voz ou velocidade e **não** encerra os testes que exigem participação do leitor. Também não substitui medição física no S24 FE, muito menos em aparelho de 4 GB.

## Resumo

- A geração antecipada **não acelera o Kokoro**: ela remove a restrição de tempo real do caminho de audição e desloca a síntese para outro momento.
- Com o FP32/CPU medido (RTF sustentado 0,817), a progressiva é confortável em 0,9× e 1,0×, limítrofe em 1,15× e inviável em 1,5×/2,0×. Mas 2× **antecipado** é viável no mesmo motor, preservando a voz Alex já aprovada.
- O ganho de bateria durante a audição vem de **preparar no carregador**; preparar na bateria apenas desloca a mesma energia e, em 2× por hora de relógio, até aumenta a demanda.
- A meta de 2 s de primeiro áudio não é resolvida automaticamente por segmentação; a preparação cumpre a meta mudando a premissa (conteúdo já preparado). Os critérios precisam ser separados por cenário.
- “Preparação obrigatória em 1,5×/2,0×” deve ser uma política por capacidade medida, não uma regra fixa por velocidade: uma GPU com RTF < 0,5 pode sustentar 2× progressivo.
- No alvo de 4 GB, a antecipação ajuda a **reproduzir** (motor descarregado), mas não necessariamente a **preparar** (pico de ~1 GB no FP32); a compatibilidade continua sem prova.
- O próximo passo é um protótipo físico pequeno, com medição autônoma de bateria, cache, preparação, audição cega e teste em 4 GB — não a adoção de arquitetura.

---

## 1. Pergunta e limites

A pergunta é se uma arquitetura híbrida — geração progressiva em pequenos segmentos durante a leitura, mais geração antecipada local em escopo escolhido pelo leitor — é preferível às rotas de otimização do Kokoro já investigadas, especialmente para:

- reduzir o consumo de bateria durante a audição;
- melhorar estabilidade e desempenho;
- viabilizar 1,5× e 2,0× sem esconder a dependência de preparação;
- preservar a voz Alex já aceita e a possibilidade de Santa/Dora;
- funcionar, ou não, em Android de 4 GB de RAM.

O que **não** está decidido aqui:

- qual runtime, precisão ou pacote adotar;
- se a voz gerada por outro frontend é aceitável;
- se 2× é confortável para o leitor;
- se o alvo de 4 GB continua obrigatório;
- se a geração antecipada deve ser o modo padrão, opcional ou obrigatório em alguma velocidade;
- qual codec, quota de armazenamento ou política de cache usar em produção.

A escolha de arquitetura pertence ao ticket [#10](https://github.com/rhlambertucci/voxlibris/issues/10), que agora também depende desta avaliação.

---

## 2. Base de evidência e seus limites

### 2.1 O que foi medido no S24 FE

O protótipo usou Kokoro FP32, sherpa-onnx 1.13.8, quatro threads de CPU, frontend eSpeak `pt-br`, voz Alex (`pm_alex`, ID 43), PCM 24 kHz mono. As sessões relevantes:

| Sessão | Condição | Resultado principal |
|---|---|---|
| `1792779302963-short-43` | Curta, motor frio | Primeiro áudio estimado em **16,381 s**; PSS de pico **717,9 MiB**; RTF 0,574 |
| `1792781316014-reference-43` | 30 min, versão 0.1 | 675,7 s de áudio; **1 falta de 1,89 s**; PSS **879,8 MiB**; bateria 51% → 48% com USB |
| `1792782357462-reference-43` | 30 min, versão 0.2 | 1.800 s; **zero faltas**; primeiro áudio **16,848 s**; PSS **966,4 MiB**; RSS **1.032,1 MiB**; RTF mediano **0,817**, máximo **0,941**; bateria 47% → 39% com USB; temperatura máxima da bateria **40,0 °C** |
| `1792784207713-fast-43` | 2×, versão 0.2 | **3 faltas**, **28,68 s** de alimentação esgotada, 48,03 s de áudio; primeiro áudio **20,225 s**; RTF mediano **0,824**, máximo **0,841**; PSS **943,7 MiB** |
| `1792785312896-reference-43` | Retomada parcial | Ponto preservado; **1 falta de 1,425 s** após 10,583 s restantes |

A sessão de 30 min de 0.2 é a única evidência de sustentação contínua com zero faltas na configuração medida. A tentativa em 2× foi encerrada antes de dez minutos por violar o critério de continuidade.

### 2.2 O que esses números não provam

- **Bateria autônoma:** o aparelho estava conectado por USB nas sessões longas. A variação 47% → 39% mede o saldo líquido com USB, não o consumo sem carregador. Não é base para estimar autonomia.
- **Sustentação em 2×:** a falha foi da configuração FP32/CPU testada, não de todas as rotas Kokoro.
- **Qualidade em 2×:** a sessão falhou antes de uma audição completa; não há aprovação de conforto ou compreensão em 2×.
- **4 GB:** não houve aparelho físico de 4 GB. O alvo global continua sem comprovação.
- **Curto vs. sustentado:** o ensaio curto teve RTF 0,574, enquanto a sessão de 30 min teve mediana 0,817 e máxima 0,941. Aquecimento, throttling e carga sustentada importam; medições curtas superestimam o desempenho.
- **Livro único:** o corpus é Dom Casmurro, repetido com nova síntese. Não representa todos os capítulos, diálogos, pontuação ou idiomas.

### 2.3 O relatório de #14 é documental

O relatório de #14 compara runtimes e precisões com fontes primárias e benchmarks de terceiros. Ele não mediu LiteRT GPU no S24 FE, não mediu consumo de bateria e não testou a qualidade auditiva do frontend C++ do LiteRT. Os valores de RTF 0,12–0,50 e PSS 340–500 MB são **evidência documental de terceiros**, não resultados do aparelho do leitor.

---

## 3. Desambiguação necessária: velocidade de síntese ≠ velocidade de reprodução

Esta distinção é central e não pode ficar implícita.

- `s` = velocidade de **síntese** (parâmetro `speed` do Kokoro). `s > 1` produz menos segundos de áudio para o mesmo texto.
- `p` = velocidade de **reprodução** (time-stretch do player, `PlaybackParams`). `p > 1` consome mais segundos de áudio por segundo de relógio.

Para reprodução contínua sem esgotar a fila, a taxa de produção precisa superar a taxa de consumo:

```
1 / RTF > p    →    RTF < 1 / p
```

O fator `s` **cancela** nessa desigualdade: ele encurta o áudio e o tempo de reprodução na mesma proporção. Portanto, aumentar `s` não resolve a barreira de tempo real; apenas reduz a duração e o armazenamento. O que define a viabilidade progressiva é `p` e o RTF sustentado do motor.

Na prática, `s` pode alterar ligeiramente o RTF por overhead de chamada e por diferenças de duração; a desigualdade vale com o RTF medido na mesma condição de `s`. O importante é não usar `s` como se ele reduzisse a exigência de tempo real.

### 3.1 Limites por velocidade de reprodução

Com RTF mediano 0,817 e máximo 0,941 na sessão de 30 min:

| `p` (reprodução) | RTF exigido (`< 1/p`) | Situação com FP32/CPU medida |
|---:|---:|---|
| 0,9× | < 1,111 | Folga confortável; 0,941 < 1,111 |
| 1,0× | < 1,000 | Passa; foi a condição dos 30 min com zero faltas |
| 1,15× | < 0,870 | **Limítrofe**: a mediana passa, o máximo 0,941 não passa; sobretudo com throttling |
| 1,5× | < 0,667 | **Não passa** (mediana 0,817) |
| 2,0× | < 0,500 | **Não passa**; medido com 3 faltas |

Consequências:

- Se o leitor chama de “0,9×, 1,0× e 1,15×” as velocidades de **síntese** com reprodução em 1×, as três são plausíveis na configuração medida, mas 1,15× ainda tem pouca margem térmica.
- Se chama de “1,15×” a velocidade de **reprodução**, ela é limítrofe e não deve ser prometida como sustentada sem teste dedicado.
- 1,5× e 2,0× não são sustentáveis progressivamente no FP32/CPU medido, independentemente de `s`.

### 3.2 Primeiro áudio: a meta de 2 s não é automaticamente resolvida por sentença

O atraso de 16,85 s foi causado sobretudo por submeter um parágrafo inteiro (~26,6 s de áudio) ao motor. Segmentar por sentença reduz esse bloqueio, mas a conta não fecha automaticamente na meta de 2 s:

- uma sentença de 3,5 s de áudio, com RTF 0,82, consome ~2,87 s de síntese;
- somando overhead e carga do motor (~1,0 s), o primeiro áudio fica em ~3,9 s com motor frio e ~2,9 s com motor quente;
- para ficar abaixo de 2 s com motor quente, seria preciso uma primeira sentença de ~2,4 s ou menos, ou um motor com RTF ≤ 0,57.

Ou seja: segmentação por sentença pode atender à meta de **5 s com motor descarregado**, mas provavelmente **não** à de **2 s com motor carregado**, a menos que a primeira unidade seja muito curta — o que pode piorar a prosódia. A geração antecipada do primeiro trecho atende às duas metas com folga, porque o player só lê/decodifica um arquivo; mas isso **muda a premissa da meta**.

**Recomendação de critério:** separar formalmente

1. **não preparado, motor frio:** ≤ 5 s;
2. **não preparado, motor quente:** ≤ 2 s (a comprovar; pode exigir motor mais rápido ou primeira unidade curta);
3. **preparado:** ≤ 2 s (esperado < 1 s), sem carregar o motor de TTS.

Sem essa separação, a geração antecipada “cumpre” a meta apenas porque a preparação aconteceu antes do cronômetro — o que pode ser legítimo, mas precisa ser uma decisão explícita, não um relaxamento silencioso.

---

## 4. Modelo de preparação, armazenamento e energia

### 4.1 Tempo de preparação

Para um livro com `H` horas de áudio nominais a 1×, a síntese em velocidade `s` produz `H/s` horas de áudio. O tempo de CPU é:

```
T_prep = RTF × (H / s)
```

Com `s = 1,15` (a referência aprovada) e RTF sustentado de 0,82:

| Escopo preparado | Áudio a gerar | RTF 0,82 | RTF 0,50 | RTF 0,35 | RTF 0,12 |
|---|---:|---:|---:|---:|---:|
| 5 min nominais | 4,35 min | **3,6 min** | 2,2 min | 1,5 min | 0,5 min |
| 30 min nominais | 26,1 min | **21,4 min** | 13,0 min | 9,1 min | 3,1 min |
| 1 capítulo (~1 h) | 52,2 min | **42,8 min** | 26,1 min | 18,3 min | 6,3 min |
| Livro de 10 h | 8,70 h | **7,13 h** | 4,35 h | 3,04 h | 1,04 h |

Os valores de RTF 0,50/0,35/0,12 são cenários, não medições no S24 FE. O RTF 0,82 é a mediana sustentada medida; throttling pode elevar o tempo real. Preparar o livro inteiro no FP32/CPU é uma tarefa de uma noite, não de minutos; preparar 5 min é rápida, mas ainda custa alguns minutos.

### 4.2 Armazenamento

PCM 24 kHz mono:

| Formato | Taxa | 1 h de áudio | Livro de 10 h (s=1,15) |
|---|---:|---:|---:|
| Float32 | 96 KB/s | 345,6 MB | **3,01 GB** |
| PCM 16-bit | 48 KB/s | 172,8 MB | **1,50 GB** |
| Opus 32 kbps | 4 KB/s | 14,4 MB | **125 MB** |
| Opus 48 kbps | 6 KB/s | 21,6 MB | **188 MB** |
| Opus 64 kbps | 8 KB/s | 28,8 MB | **250 MB** |

Conclusões:

- livro inteiro em PCM Float32 é inviável para uma biblioteca; PCM 16-bit ainda é pesado;
- Opus 32–48 kbps torna o livro inteiro barato em armazenamento, mas introduz codificação lossy e exige validação auditiva;
- uma arquitetura em camadas — PCM só para o buffer quente (alguns minutos), Opus para o cache frio — é a hipótese mais razoável a testar;
- armazenar uma versão por velocidade multiplica o custo. Se o cache for canônico (uma síntese) e a velocidade for aplicada no player, o armazenamento não cresce com o número de velocidades. Isso precisa ser validado auditivamente.

### 4.3 Modelo de energia

Separar três métricas evita conclusões erradas:

1. **Energia total por livro:** `E_total = E_síntese + E_reprodução + E_IO`. A síntese do livro é praticamente a mesma, seja progressiva ou antecipada; a reprodução cai pela metade em 2×.
2. **Bateria gasta durante a audição:** na geração progressiva, inclui a síntese feita naquele intervalo; na antecipada com preparação no carregador, inclui apenas reprodução/decodificação.
3. **Autonomia por hora de relógio ouvindo:** na progressiva em 2×, é preciso sintetizar 2 h de áudio por hora de relógio, o que dobra a demanda de CPU; na antecipada, a CPU de TTS não está no caminho da audição.

A geração antecipada **não reduz** a energia total de síntese; ela **desloca** essa energia para outro momento. O ganho de bateria durante a audição vem de preparar enquanto o aparelho está carregando. Se a preparação for feita na bateria, a energia total tende a ser parecida com a progressiva — e pode ser pior em 2× por hora de relógio, porque é preciso preparar 2 h de conteúdo para cada hora ouvida.

O único ganho de energia total vem de um motor mais eficiente (por exemplo, GPU com melhor desempenho por watt), de evitar re-síntese (cache reutilizado em releituras ou mudanças de velocidade) ou de reduzir o tempo de reprodução.

### 4.4 O que a medição de 47% → 39% permite dizer

Com bateria de ~4.700 mAh, 8% ≈ 376 mAh em 30 min, ou ~752 mA médios; a ~3,86 V, ~2,9 W **líquidos com USB conectado**. Isso é apenas ordem de grandeza: o aparelho estava carregando e descarregando ao mesmo tempo, a bateria estava baixa e a tela não ficou apagada o tempo todo. **Não** usar esse número como consumo autônomo.

Se, hipoteticamente, a síntese sustentada custar ~3 W e a reprodução preparada custar ~0,3–0,5 W:

- 10 h de livro no FP32/CPU a 0,82 exigiriam ~7,1 h de CPU ≈ 21 Wh de síntese ≈ 1,2 ciclo da bateria;
- ouvir 10 h preparadas a 1× custaria ~3–5 Wh; a 2×, ~1,5–2,5 Wh (metade do tempo de reprodução);
- preparar no carregador removeria a maior parcela da conta durante a audição.

Esses números são **ilustrativos** e servem para dimensionar o experimento, não para afirmar autonomia. A primeira coisa a medir é `P_síntese` e `P_reprodução` no aparelho, sem USB.

---

## 5. Matriz comparativa

Legenda: “prep. 10 h” é o tempo de preparar um livro de 10 h nominais em `s=1,15`; “RAM” é pico de PSS durante a síntese; “2× prog.” é a viabilidade de 2× sem preparação; “2× prep.” é a viabilidade de 2× com áudio preparado.

| Rota | Prep. 10 h | Armazenamento (Opus 32) | Energia total | Autonomia na audição | RAM de pico | 4 GB | 2× prog. | 2× prep. | Voz Alex aprovada | Risco |
|---|---:|---:|---|---:|---|---|---|---|---|---|
| **Sherpa FP32/CPU, progressivo** | 7,1 h | 125 MB | Alta: síntese + reprodução | Baixa: TTS no caminho | ~0,97 GB (medido) | Reprodução ok; preparação arriscada | **Não** (RTF 0,82 > 0,5) | Sim, com qualidade a validar | **Sim** (1×, 30 min) | Baixo; já medido |
| **Sherpa FP32/CPU, antecipado** | 7,1 h | 125 MB | Alta; deslocada para o carregador | **Alta** (só reprodução) | ~0,97 GB na preparação; baixa na reprodução | Melhor na reprodução; preparação ainda arriscada | Não | **Sim**, qualidade a validar | **Sim** (PCM; codec a validar) | Baixo/médio; cache e background |
| **LiteRT GPU FP16, progressivo** | 1,0–4,4 h (RTF 0,12–0,50) | 125 MB | Provavelmente menor | Média/alta | 340–500 MB (terceiros) | Melhor | **Possível** se RTF < 0,5 com margem; desconhecido no Xclipse | Sim | **Não** (novo frontend) | Alto: build nativo, shaders, AAR |
| **LiteRT GPU FP16, antecipado** | 1,0–4,4 h | 125 MB | Menor | **Alta** | 340–500 MB (terceiros) | Melhor | Possível | **Sim** | **Não** | Alto |
| **Sherpa INT8/CPU** | Mais lento | 125 MB | — | — | ~0,8 GB | Ruim | Não | Sim, mas com corrupção | Não | **Reprovado** documentalmente |
| **ONNX Runtime direto** | ~FP32 | 125 MB | ~FP32 | Baixa | ~0,9 GB | Ruim | Não | Sim | Sem frontend | **Reprovado** por custo/benefício |

Observações:

- Os tempos de preparação da rota GPU usam RTF de terceiros; não são medições no S24 FE. O RTF 0,12 é de S26; 0,50 é de Pixel 10 Pro; o Xclipse 940 do Exynos 2400e está entre esses extremos apenas como hipótese.
- O armazenamento é o mesmo porque o áudio de saída é o mesmo; o que muda é o tempo e a RAM para produzi-lo.
- “Energia total” e “autonomia na audição” não são a mesma coisa: a rota GPU pode reduzir a primeira; a preparação no carregador melhora a segunda em qualquer rota.

---

## 6. Avaliação crítica

### 6.1 A geração antecipada é uma arquitetura de escalonamento e robustez, não uma otimização do Kokoro

Ela não torna o modelo mais rápido nem mais leve. Ela remove a restrição de tempo real do caminho de audição: o motor pode gerar no ritmo que conseguir, e o player consome um arquivo pronto. Isso resolve duas coisas de naturezas diferentes:

- **continuidade:** não há falta de áudio por RTF insuficiente;
- **latência de início:** o primeiro trecho preparado abre em milissegundos, sem carregar o motor.

Em troca, introduz tempo de preparação, armazenamento, execução em segundo plano, invalidação de cache e novos modos de falha (arquivo parcial, corrompido, apagado, versão de voz/modelo diferente). É uma troca de risco, não um ganho gratuito.

### 6.2 Ela muda o ranking das rotas de Kokoro

O relatório de #14 conclui que a rota LiteRT GPU é a única com viabilidade documental de RTF < 0,50 e, por isso, a candidata primária para 2×. Essa conclusão é correta **para 2× progressivo**. Com geração antecipada, o 2× deixa de exigir RTF < 0,50: qualquer motor que produza o áudio antes da reprodução serve. O FP32/CPU já aprovado, com RTF 0,82, passa a ser uma rota de 2× desde que a preparação seja aceitável e que o time-stretch (ou a síntese em 2,0) seja aprovado auditivamente.

Isso não elimina o valor da rota GPU:

- ela reduz o tempo de preparação de ~7 h para ~1–4 h por livro;
- reduz a RAM de pico, o que importa no alvo de 4 GB;
- pode permitir 2× progressivo, sem preparação;
- pode reduzir a energia total de síntese.

Mas a GPU deixa de ser **pré-requisito** para 2×. O FP32 antecipado é a rota de menor risco para preservar a voz já aprovada; a GPU é a rota de melhor desempenho e menor RAM, se funcionar no Xclipse. A escolha entre elas depende de tempo de preparação, 4 GB e apetite por risco nativo — não de uma barreira de RTF que a preparação contorna.

### 6.3 Progressiva continua sendo a melhor para começar sem preparação

A geração progressiva é insubstituível para o caso “abrir o livro e ouvir agora”, sem esperar, sem armazenar e sem preparar. Ela deve continuar existindo como fallback e como modo padrão de primeiro uso.

No FP32/CPU medido:

- 0,9× e 1,0× são confortáveis;
- 1,15× é limítrofe e não deve ser prometido sem teste;
- 1,5× e 2,0× não são sustentáveis.

Portanto, a resposta à pergunta “a antecipada deve ser obrigatória para 1,5× e 2,0×?” é: **depende do motor e do aparelho, não da velocidade em abstrato**. Uma regra fixa “1,5× e 2,0× exigem preparação” seria correta hoje no FP32/CPU e possivelmente errada em uma GPU com RTF < 0,35. A política deve ser baseada em capacidade medida:

```
progressiva suportada para p  ⇔  RTF_p95 ≤ (1/p) × (1 − margem)
```

com margem de segurança (por exemplo, 15–20%) e confirmação de 30 min sem faltas. Se a condição falhar, a velocidade fica disponível apenas com preparação, ou indisponível, com aviso claro. Não se deve reduzir a velocidade silenciosamente.

### 6.4 Cache canônico + time-stretch é a alavanca de armazenamento, mas exige aprovação auditiva

Se cada velocidade gerar seu próprio áudio, o armazenamento cresce com o número de velocidades e a preparação se repete. Se o áudio for gerado uma vez (por exemplo, em `s=1,15`, a referência aprovada) e a velocidade for aplicada no player, um único cache serve 0,9×, 1,0×, 1,15×, 1,5× e 2,0×. Isso simplifica muito o armazenamento e permite troca instantânea de velocidade.

O risco é auditivo: time-stretch não é perceptual ou acusticamente equivalente à síntese naquela velocidade. O leitor aprovou Alex com **síntese 1,15 + reprodução 1,0**; não aprovou time-stretch de 1,15 nem de 2,0. Há duas formas de obter velocidade no modo preparado, e elas não são equivalentes:

- **síntese na velocidade final + reprodução 1,0×:** o Kokoro já gera o áudio mais curto; pode soar mais natural, mas a qualidade do parâmetro `speed` acima de 1,15 não foi aprovada e o áudio ocupa menos espaço;
- **síntese canônica + time-stretch no player:** preserva uma única síntese e permite troca instantânea, mas pode introduzir artefatos e alterar timbre.

A validação precisa comparar, às cegas:

- síntese 1,15 + reprodução 1,0 (referência aprovada);
- síntese 1,0 + time-stretch 1,15;
- síntese 1,15 + time-stretch 1,15;
- síntese 1,5 + reprodução 1,0 e síntese 2,0 + reprodução 1,0;
- síntese 1,0 + time-stretch 1,5 e 2,0;
- PCM vs. Opus 32/48/64 kbps.

Se o time-stretch falhar, a alternativa é cache por velocidade para as velocidades em que a síntese for aprovada — o que aumenta o armazenamento, mas preserva a qualidade. Se a síntese em 2,0 for aprovada, ela também reduz o áudio armazenado pela metade em relação a 1,0, o que pode compensar o custo de um cache por velocidade.

### 6.5 4 GB: a antecipada ajuda na reprodução, não necessariamente na preparação

No FP32/CPU, o pico medido foi ~0,97 GB de PSS durante a síntese. Em um aparelho de 4 GB, isso é uma fração grande da RAM total e disputa com o sistema e outros aplicativos. A vantagem da antecipação é que, durante a **reprodução**, o motor de TTS pode ser descarregado: sobra o player, o cache e buffers pequenos. Isso é o oposto da progressiva, que mantém o motor residente durante toda a audição.

Mas a **preparação** continua com o pico de ~1 GB. Se o alvo de 4 GB for rígido, a antecipação sozinha não resolve: é preciso um motor de menor RAM (a rota GPU, se estável) ou preparar apenas quando o aparelho estiver ocioso/carregando, sem reprodução concorrente. Também é preciso testar se o Android/Samsung mata o serviço de preparação em segundo plano.

Conclusão: a antecipação é provavelmente a melhor forma de **ouvir** em 4 GB com o FP32, mas não é prova de que **preparar** em 4 GB seja viável. O alvo continua sem comprovação até teste físico.

### 6.6 Estabilidade: menos faltas de áudio, mais modos de falha

A antecipação elimina a causa medida das faltas (RTF > 1/p) e permite verificar o áudio antes de ouvir. Isso pode aumentar a confiabilidade percebida. Mas adiciona:

- preparação interrompida por Doze, economia de bateria ou política da Samsung;
- execução de longa duração em segundo plano: serviço em primeiro plano/WorkManager, limites de tipo de serviço do Android 16 e política de fabricante; validar no aparelho;
- arquivo parcial/corrompido, disco cheio, cache evictado durante a reprodução;
- cache antigo após mudança de voz, modelo, frontend ou segmentação;
- necessidade de retomar a preparação sem refazer o que já foi feito;
- concorrência entre preparação e reprodução, que pode piorar a RAM e a térmica.

Uma implementação ingênua pode ser **menos** estável que a progressiva. A arquitetura só é vantajosa se incluir: escrita atômica (`.part` + rename), manifesto por segmento com hash/duração/versão, retomada, verificação na reprodução, fallback para progressiva, quota e pin do livro atual. Isso é custo de engenharia real, não detalhe.

### 6.7 Bateria: o ganho vem de preparar no carregador, não de “preparar” em si

A pergunta “a antecipada reduz o consumo durante a audição?” tem duas respostas:

- **Sim, se a preparação ocorrer no carregador.** A audição vira reprodução/decodificação; a CPU de TTS sai do caminho. Em 2×, o tempo de reprodução por livro cai pela metade, então a bateria por livro cai ainda mais.
- **Não necessariamente, se a preparação ocorrer na bateria.** A mesma energia de síntese é gasta, só que antes; em 2× por hora de relógio, a demanda de preparação até dobra. O total por livro pode ser parecido; o pico de potência e a térmica podem ser piores.

Além disso, a vantagem de bateria durante a audição não é exclusiva da antecipação: um motor GPU eficiente também reduz a energia de síntese. Mas, se o objetivo é “ouvir sem gastar bateria”, preparar no carregador é o mecanismo mais direto e independente do runtime.

### 6.8 A meta de primeiro áudio precisa ser redefinida por cenário

A antecipação pode cumprir 2 s de primeiro áudio trivialmente, porque o motor não é carregado e o arquivo já existe. Isso é legítimo para o cenário “conteúdo preparado”, mas não deve ser contado como cumprimento da meta de “conteúdo não preparado”. A segmentação por sentença provavelmente cumpre 5 s frio, mas não 2 s quente no FP32. Recomenda-se aceitar critérios separados e medir os três cenários, em vez de um número único que muda de significado conforme o modo.

### 6.9 Limites de evidência e risco de overfitting

- Um aparelho, um livro, um corpus repetido, uma voz.
- RTF curto ≠ RTF sustentado; a térmica altera o resultado.
- Bateria medida com USB não é autonomia.
- 2× não foi aprovado auditivamente; a falha de continuidade impediu a avaliação de conforto.
- 4 GB não foi testado.
- A rota GPU é documental; o Xclipse 940 pode falhar em shaders FP16, throttling ou estabilidade.
- O comportamento de background varia por fabricante e versão do Android; o S24 FE não representa um 4 GB genérico.

---

## 7. Protocolo experimental recomendado

O objetivo não é provar uma arquitetura, mas **falsificar** as hipóteses que a sustentam. O experimento é pequeno, within-subject, com o leitor no circuito auditivo e o agente na instrumentação.

### 7.1 Instrumentação mínima no protótipo

Adicionar ao APK descartável, sem integrar em produção:

1. **Modo preparar:** sintetizar `N` minutos/capítulo/livro para arquivos, com segmentação configurável, codec configurável (PCM s16/Opus) e manifesto.
2. **Modo reproduzir preparado:** tocar os arquivos sem carregar o motor de TTS; descarregar o motor após a preparação.
3. **Modo progressivo:** o pipeline atual, com segmentação por sentença/parágrafo e fila limitada.
4. **Medição de energia:** `BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER` (µAh), `CURRENT_NOW`, `VOLTAGE`, temperatura, `plugged`, `screen_interactive`; amostragem a cada 1 s; marcadores de início/fim de preparação e reprodução. Validar a resolução/estabilidade do contador no Samsung contra `dumpsys batterystats --reset` e `--charged`; se o contador for grosseiro, usar sessões mais longas e repetições.
5. **Medição de sistema:** PSS/RSS, `VmHWM`, `dumpsys thermalservice`, `dumpsys cpuinfo`, `dumpsys batterystats`, Perfetto quando disponível.
6. **Medição de áudio:** underruns, frames escritos/apresentados, RTF por segmento, primeiro áudio, bytes e duração por segmento.
7. **Integridade:** hash por segmento, escrita atômica, retomada, fallback.

Sem esses campos, o experimento de bateria vira opinião.

### 7.2 Controles

- S24 FE físico, mesma unidade, mesma versão de Android.
- Bateria inicial 80 ± 2%, **sem USB**, tela apagada, modo avião, Bluetooth desligado no cenário base, volume fixo, brilho fixo (se tela acender), mesma temperatura ambiente (25 ± 2 °C). O Bluetooth/carro adiciona consumo de rádio e deve ser medido em sessão separada, não misturado ao cenário base.
- 10 min de repouso entre condições; mesma posição; sem capa que altere térmica.
- Mesmo corpus, mesmo livro, mesma voz, mesmo `s`.
- Ordem das condições contrabalanceada; 3 repetições por condição de energia.
- Medir o idle de 30 min como linha de base e subtrair.
- Para preparação no carregador, medir tempo/térmica; para energia de parede, usar medidor USB e registrar perdas, sem somar ao consumo autônomo.

### 7.3 Sessões

| Sessão | Condição | Duração | Medidas principais |
|---|---|---:|---|
| E0 | Idle, tela apagada | 30 min | Linha de base de bateria |
| E1 | Preparar 10 min de áudio (`s=1,15`), sem USB | ~8 min | mAh, tempo, PSS, temperatura |
| E2 | Reproduzir 30 min preparados, 1,0×, motor descarregado; preparação concluída antes e fora da janela | 30 min | mAh, underruns, PSS |
| E3 | Reproduzir 30 min preparados, 2,0×, motor descarregado; preparação concluída antes | 30 min (~60 min de conteúdo nominal) | mAh, underruns, PSS |
| E4 | Progressivo 1,0× (`s=1,15`, referência aprovada) | 30 min | mAh, RTF, underruns |
| E5 | Progressivo com reprodução 1,15× (`s=1,0` ou `s=1,15`; registrar qual) | 30 min | mAh, RTF, underruns |
| E6 | Progressivo 2,0× (controle de falha) | 10 min | underruns, RTF |
| E7 | Preparar 1 capítulo (~1 h), variantes PCM/Opus | ~50 min por variante | tempo, bytes, PSS, temperatura |
| E8 | Audição cega A/B | 45 min | preferência, naturalidade, compreensão |
| E9 | Aparelho de 4 GB (se disponível) | 60 min | LMK, PSS, conclusão |

O mínimo viável: E0–E4 com 3 repetições; E5–E6 como controles; E7–E8 em paralelo; E9 separado. Isso já consome várias horas de aparelho e não precisa ser feito em um único dia.

### 7.4 Hipóteses falsificáveis

| ID | Hipótese | Critério de aceitação | O que falsifica |
|---|---|---|---|
| H1 | Reprodução preparada gasta menos bateria durante a audição que a progressiva | 1,0× preparado ≤ 50% do mAh/hora da progressiva 1,0×, com a preparação fora da janela medida | ≥ 70% torna o ganho marginal |
| H2 | 2× preparado é sustentável | 30 min, zero underruns, 3 repetições | qualquer underrun |
| H3 | Preparação é tolerável | 5 min ≤ 5 min; 1 h ≤ 60 min; 10 h ≤ 9 h no FP32 | acima disso, a UX de preparação é ruim |
| H4 | Opus é aceitável e barato | 32/48 kbps ≤ 150/220 MB por 10 h e A/B não pior que PCM | artefatos ou preferência clara por PCM |
| H5 | RAM é compatível com 4 GB | PSS de preparação ≤ 1,0 GB; reprodução após descarregar ≤ 300 MB; sem LMK | LMK, swap ou kill |
| H6 | Primeiro áudio atende por cenário | preparado ≤ 2 s; não preparado frio ≤ 5 s; quente ≤ 2 s (a testar) | não preparado quente > 2 s |
| H7 | Time-stretch preserva a qualidade | A/B cego não pior que a referência aprovada | preferência clara pela síntese na velocidade |
| H8 | 4 GB prepara e reproduz | ciclo completo sem kill | kill/instabilidade |

H1 é a hipótese central para bateria. Se ela falhar, a antecipação pode ainda valer por continuidade/latência, mas não por autonomia. H6 é a hipótese central para o primeiro áudio: se o modo não preparado quente não chegar a 2 s, a meta precisa ser revista ou o motor trocado, não maquiada pela preparação.

### 7.5 Métricas e forma de reportar

- **Bateria:** mAh e Wh por 30 min de relógio; mAh por hora de conteúdo; mAh por livro extrapolado; sempre com mediana e faixa de 3 repetições.
- **Energia total:** separar preparação, reprodução e idle; não somar USB com bateria.
- **Preparação:** tempo de parede, tempo de CPU, RTF, PSS de pico, temperatura máxima, throttling.
- **Armazenamento:** bytes por hora e por livro, por codec; tempo de encode/decode; latência de seek.
- **Continuidade:** underruns por hora, segundos de alimentação esgotada, RTF p50/p95/max.
- **Latência:** primeiro áudio por cenário (preparado, frio, quente), com método de timestamp e `acoustic_measurement=false` explicitado.
- **Qualidade:** A/B cego, preferência, naturalidade, compreensão, fadiga; sem aprovação automática pelo agente.

### 7.6 Critérios de decisão (não de adoção)

- Se H1 e H3 passarem, a antecipação tem justificativa de bateria e UX para escopos curtos/médios; o livro inteiro continua opcional no carregador.
- Se H1 falhar e H3 passar, a antecipação ainda pode ser justificada por continuidade/latência, mas não por autonomia.
- Se H6 (quente não preparado) falhar, a meta de 2 s precisa ser redefinida ou o motor otimizado; não contar a preparação como cumprimento.
- Se H7 falhar em 1,15×, o cache canônico não serve para as velocidades baixas; usar cache por velocidade ou restringir o time-stretch.
- Se H5/H8 falharem em 4 GB, a rota GPU ou uma revisão do alvo de 4 GB volta à mesa.
- Se H2 falhar no FP32, 2× exige preparação nesse motor; se a GPU passar H2, 2× progressivo pode ser oferecido nela.

---

## 8. Recomendação condicional (hipótese a testar, não arquitetura)

A hipótese mais promissora não é “progressiva **ou** antecipada”, mas **um único pipeline com duas políticas**:

1. **Segmentação e cache compartilhados:** o mesmo texto segmentado, o mesmo manifesto e o mesmo armazenamento servem aos dois modos. Isso evita duas implementações divergentes.
2. **Progressiva como modo de entrada:** ao abrir/tocar um livro não preparado, gerar por sentença e tocar assim que o primeiro trecho estiver pronto; fila limitada e lookahead, como no protótipo 0.2.
3. **Antecipada em camadas:** preparar automaticamente os primeiros 2–5 min (ou o capítulo atual) quando o livro é importado/aberto; oferecer “capítulo” e “livro inteiro” como opções explícitas, com ETA, armazenamento estimado e restrição a carregamento para o livro inteiro.
4. **Cache canônico comprimido:** uma síntese por voz/livro, em Opus 32–48 kbps, com PCM apenas para o buffer quente; velocidade aplicada no player, se o A/B aprovar; caso contrário, cache por velocidade para 0,9/1,0/1,15.
5. **Motor descarregado na reprodução:** após preparar, liberar o TTS; isso reduz a RAM durante a audição e ajuda no alvo de 4 GB. Se o leitor trocar para conteúdo não preparado, recarregar o motor sob demanda e voltar à progressiva.
6. **Velocidade por capacidade:** 0,9/1,0 progressivas; 1,15 progressiva só se o teste sustentar; 1,5/2,0 com preparação no FP32; se a GPU sustentar 2× progressivo, oferecer sem preparação. Nada de regra fixa por velocidade.
7. **Fallback e integridade:** se o cache falhar, tocar progressivo; se a preparação for interrompida, retomar; se o disco encher, parar sem apagar o livro atual; se a voz/modelo mudar, invalidar.
8. **Bateria:** preparação de livro inteiro apenas no carregador por padrão; na bateria, preparar apenas o primeiro buffer/capítulo com consentimento e estimativa. Isso é o que transforma a antecipação em ganho de autonomia.

O que essa recomendação **não** faz: escolher LiteRT GPU vs. Sherpa FP32, aprovar Opus, aprovar time-stretch, definir 2× como requisito ou declarar 4 GB compatível. Tudo isso depende do protocolo acima e da audição do leitor.

---

## 9. Perguntas para decisão humana

1. A prioridade é **começar em 2 s** ou **nunca ter falta de áudio**? As duas coisas favorecem preparação, mas custam tempo/armazenamento.
2. Quanto tempo de preparação é aceitável para “alguns minutos”, “capítulo” e “livro inteiro”? 5 min? 1 h? Uma noite?
3. Qual quota de armazenamento para áudio é aceitável (por livro e total)? 150 MB/livro? 1 GB? 5 GB?
4. Preparar no carregador é aceitável como padrão para o livro inteiro? O aplicativo precisa funcionar bem sem nunca carregar durante a preparação?
5. 2× é requisito para **todos** os livros ou apenas para conteúdo preparado? 1,5× é requisito? O leitor aceitaria 2× apenas como modo “preparado”?
6. O alvo de 4 GB continua obrigatório na primeira versão ou pode ser validado depois? Há aparelho físico de 4 GB disponível?
7. A referência de qualidade é Alex com **síntese 1,15 + reprodução 1,0**; time-stretch em 1,15 e 2,0 pode ser avaliado como modo separado, ou precisa ser indistinguível?
8. O cache pode ser Opus lossy ou precisa ser PCM? Há preocupação com fidelidade, tamanho ou backup?
9. A troca de velocidade precisa ser instantânea? Se sim, o cache canônico + time-stretch é muito mais atraente.
10. O leitor prefere que a preparação seja automática ou explícita? Notificação de progresso, ETA e consumo estimado são desejáveis?

---

## 10. Fontes e rastreabilidade

- [Resultados físicos do S24 FE](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/RESULTS.md)
- [Resumo de evidências JSONL](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/evidence/published/summary.json)
- [Pareceres humanos](https://github.com/rhlambertucci/voxlibris/blob/e6e565f08da9a32b60b67afa1b33dba00fc35ed2/prototypes/android-s24fe/human-observations.json)
- [Relatório de Kokoro otimizado (#14)](https://github.com/rhlambertucci/voxlibris/blob/d586323932e254890d0123124cd88f1a14f9eb45/docs/research/kokoro-s24fe-otimizado.md)
- [Resolução da Issue #9](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311)
- Android `BatteryManager`: <https://developer.android.com/reference/android/os/BatteryManager>
- Android `AudioTrack` / `PlaybackParams`: <https://developer.android.com/reference/android/media/AudioTrack> e <https://developer.android.com/reference/android/media/PlaybackParams>
- Serviços em primeiro plano: <https://developer.android.com/develop/background-work/services/fgs>
- WorkManager: <https://developer.android.com/topic/libraries/architecture/workmanager>
- Battery Historian: <https://developer.android.com/topic/performance/power/setup-battery-historian>
- Perfetto: <https://perfetto.dev/docs/>
- Opus: <https://opus-codec.org/docs/>

**Limite final:** este documento é insumo para decisão e para um protótipo físico. Não é aprovação de arquitetura, de voz, de precisão, de codec ou de velocidade. A decisão continua humana e depende de medição no aparelho e audição do leitor.
