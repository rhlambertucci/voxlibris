# Comparação auditiva — protótipo descartável

Experimento para [Comparar vozes com trechos literários e escolher candidatos para o celular](https://github.com/rhlambertucci/voxlibris/issues/8), no [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1).

## Abrir e ouvir

Abra `index.html` no Chrome ou Edge com um duplo clique. O arquivo contém todos os áudios e funciona sem servidor e sem internet. A pasta `audio/` contém os MP3s e WAVs individuais na cópia local de geração.

1. Ouça “Narração e ritmo” em 1,00 nas vozes A–D, com o mesmo fone e volume.
2. Compare diálogo e pronúncia nas favoritas. Anote nomes estranhos, erros, omissões ou repetições; confira também o final de cada trecho.
3. Compare 0,90 e 1,15 na narração das favoritas. São mudanças na **síntese**, com player em 1×, e não velocidades rigorosamente equivalentes entre motores.
4. Diga quais candidatos merecem seguir e quais rejeita, explicando o que mais incomodou. Nenhuma nota de corte é presumida.
5. Depois da escolha inicial, preparar audição contínua de 8–10 minutos por finalista, com texto literário aprovado pelo leitor, para investigar cansaço inicial. Uma sessão breve não comprova conforto de uma hora.

As respostas ficam em memória na página. Use “Baixar minhas respostas” para preservá-las antes de fechar/recarregar ou descreva suas impressões na conversa. O protótipo não envia respostas para a internet.

## Audição contínua das três vozes escolhidas

Abra `long-reading.html` para ouvir Alex (A), Santa (D) e Dora (C) em síntese **1,15**, com reprodução mantida em 1×. O player é independente, com os três áudios completos incorporados. Usa os capítulos I a III completos de **Dom Casmurro, de Machado de Assis**, extraídos do EPUB disponível em `Livros/`, edição Edições Câmara. O livro original não é alterado. Não inclui paratextos editoriais nem ilustrações; o texto dos capítulos pertence à obra em domínio público.

Comece por Alex. Ao terminar, diga se a voz continuou confortável, se sentiu vontade de reduzir a velocidade e se houve pronúncias, pausas, omissões ou repetições que atrapalharam. Depois compare Santa e Dora, com pausas entre audições conforme precisar. Esta etapa não solicita que 2× se torne sua preferência: o teto continua sendo uma opção de ajuste.

Os 1.753 vocábulos aproximados, por contagem de espaços, foram organizados em 53 trechos de no máximo 350 caracteres. Espaços do EPUB foram normalizados; nos títulos, I/II/III foram expandidos para um/dois/três. A prosa foi preservada. A junção dos trechos foi conferida contra os parágrafos extraídos; essa verificação do texto de entrada não comprova que o modelo narrou todas as palavras corretamente. A fala deve ser conferida pelo leitor. O texto completo está disponível no player e em `long-corpus.json`.

O método mantém o Kokoro FP32, frontend `pt-br`, quatro threads de CPU e 250 ms de pausa adicional após cada trecho. Ganho uniforme por arquivo para alvo RMS -23 dBFS, limitado por pico -1 dBFS; WAV mono/PCM16 e MP3 96 kb/s em 24 kHz. Os hashes dos modelos são os mesmos do experimento inicial. `long-manifest.json` registra corpus, configurações, durações e hashes dos áudios. Reprodução da geração no mesmo ambiente: `python prototypes/voice-audition/long_reading.py`. Os trechos intermediários ficam em cache local para permitir retomada.

Resultados técnicos: Alex 549,074 s; Santa 559,747 s; Dora 539,359 s. Os hashes dos três pares WAV/MP3 e do corpus foram conferidos; WAVs mono de 24 kHz finitos e sem clipping; os três MP3s decodificaram sem erro e carregaram integralmente no navegador, com reprodução em 1×. O player foi inspecionado em 1280 e 390 pixels, sem transbordamento horizontal na largura menor. Em resposta à pergunta sobre conforto na escuta prolongada de Alex, o leitor confirmou: **“Continua agradável”**. Não houve parecer separado de conforto prolongado para Santa e Dora. São áudios previamente gerados no computador: aprovação auditiva não comprova fila em tempo real, memória, bateria, aquecimento ou funcionamento no Android. Conforto nesta audição também não comprova ausência de cansaço após uma hora.

## Comparação dos pontos de robotização relatados

O leitor relatou uma engasgada perto de 20 s, possivelmente em “que”, e voz estranha em “São muito bonitos”, perto de 31–33 s da leitura contínua de Alex. Abra `artifact-comparison.html` para comparar os dois contextos completos em três condições: **original 1,15**, **mesmo texto agrupado em 1,15**, e **divisão original em 1,00**. `artifact-dialogue-inline.html` contém só a comparação curta do diálogo, também apresentada na conversa.

Loop de comparação: `python prototypes/voice-audition/diagnose_artifacts.py`, no ambiente do protótipo. Execução realizada; produziu os seis áudios e os players. Sinal inicial: os dois defeitos foram identificados pelo leitor no áudio original. O sinal de melhora também precisa ser auditivo e humano, pelo player/conversa. Essa é uma adaptação do loop HITL à natureza perceptiva deste protótipo: os asserts verificam identidade dos recortes e integridade, sem pretender uma regressão automática de naturalidade. Nenhuma correção foi declarada.

Fatos da linha do tempo: o primeiro trecho termina em “Sucedeu, porém, que,” perto de 19,605 s, seguido por 250 ms de pausa; o trecho seguinte começa perto de 19,855 s em “como eu estava cansado”. A fala isolada “— São muito bonitos.” ocupa aproximadamente 31,963–33,443 s. As posições são calculadas pelos frames WAV dos trechos originais e pelas pausas, não por transcrição automática.

Hipóteses mostradas ao leitor antes das novas gerações: (1) a quebra após “que” prejudica a continuidade; (2) a fala muito curta isolada prejudica a prosódia; (3) velocidade 1,15 acentua os efeitos. Original versus agrupado testa a política de divisão, mantendo voz/modelo/velocidade; original versus 1,00 testa velocidade, mantendo a divisão. Agrupar muda o contexto de síntese e as pausas entre chamadas; não isola apenas a duração do silêncio.

No primeiro caso, os trechos originais tinham lotes de 404 e 159 caracteres fonêmicos, terminando em vírgula e ponto. O parágrafo agrupado contém 564, acima de um único contexto do modelo, e o runtime o divide internamente em lotes de 287 e 276, ambos terminando em ponto. Portanto, “agrupado” não significa uma única inferência para esse parágrafo. No diálogo, os lotes originais eram de 39, 33 e 26; agrupados, formam um lote de 100. Isso confirma a mudança de contexto/divisão, não uma causa auditiva comprovada.

Os recortes originais WAV preservam exatamente os samples do WAV longo, com hash do arquivo de origem conferido. Variantes têm o ganho ajustado para aproximar o RMS do original, limitado por pico -1 dBFS; sem compressor. Mesmo Kokoro FP32, `pm_alex`, frontend `pt-br`, quatro threads, pausas adicionais de 250 ms por chamada, MP3 96 kb/s e WAV mono/PCM16 de 24 kHz. A recodificação de um recorte MP3 pode diferir nos detalhes da codificação do MP3 longo; por isso os WAVs locais também estão disponíveis se houver dúvida de codec.

Configurações, textos, limites, durações e hashes estão em `artifact-evidence.json`. Após comparar, o leitor confirmou: **nos dois pontos, a versão “Mesmo texto agrupado” em 1,15 ficou bem melhor**. O parecer foi registrado nas duas variantes agrupadas. Esse resultado favorece preservar frases e dar contexto às falas curtas na futura preparação do texto; não isola uma causa única nem comprova correção global ou resultado Android. Não houve parecer separado sobre a condição 1,00. A leitura longa anterior e suas condições foram preservadas; nenhuma mudança foi aplicada à produção ou adotada para o Android. Uma nova geração exige nova conferência auditiva; o parecer se refere aos áudios identificados pelos hashes deste experimento.

## Experimento adicional de velocidade

Após a audição, o leitor preferiu 1,15 nas amostras de síntese e perguntou por controle até 2× no aplicativo. A narração completa de Alex foi também acelerada em reprodução para 2×, com FFmpeg `atempo=2.0`, sem nova síntese. Abra `speed-2x.html`: contém o MP3 de 96 kb/s incorporado, com o player mantido em 1×, pois o áudio já está acelerado. Para reproduzir o experimento: execute `speed_preview.py` no mesmo ambiente e com os WAVs locais disponíveis. Método, hash e durações constam em `speed-evidence.json`: original de 42,198 s, resultado de 21,078 s. Hash do original conferido, WAV finito e sem clipping, MP3 decodificado sem erro. Aprovação auditiva de 2× ainda pendente.

**Síntese e reprodução têm escalas diferentes:** a amostra original de síntese 1,15 não tem duração rigorosamente igual à de um áudio sintetizado em 1,00 e reproduzido em 1,15×. A preferência por aquela amostra deve ser preservada como referência auditiva; o controle final precisará ser calibrado e ouvido no Android. Não aplicar ambos os fatores inadvertidamente. O teto de 2× foi confirmado pelo leitor como opção de ajuste para quem preferir ouvir mais rápido; sua preferência pessoal inicial permanece 1,15. Qualidade e desempenho do controle ainda precisam de validação móvel. A escolha da implementação não foi encerrada.

A documentação de [PlaybackParameters do Android Media3](https://developer.android.com/reference/androidx/media3/common/PlaybackParameters) permite ajustar velocidade mantendo o pitch, e [FFmpeg atempo](https://ffmpeg.org/ffmpeg-filters.html#atempo) documenta o ajuste de tempo usado na demonstração. Isso sustenta a viabilidade da proposta, sem comprovar processamento móvel sustentado em 2×: a geração de áudio precisa acompanhar o consumo mais rápido, com fila limitada, sem pausas, e com memória e bateria medidas no aparelho.

## Pergunta e limites

Após os trechos completos, o leitor escolheu **A/Alex como principal, D/Santa como secundária e C/Dora como alternativa feminina**, todas Kokoro 82M. B/Piper Cadu não foi aceita nesta rodada. A preferência de velocidade inicial é **1,15**, com **ajuste até 2×** disponível para outras preferências. O leitor confirmou que Alex continua agradável na escuta prolongada e que os dois pontos de voz estranha ficaram bem melhores com o texto agrupado. A [resolução canônica](https://github.com/rhlambertucci/voxlibris/issues/8#issuecomment-6371228110) foi aprovada expressamente pelo leitor e a decisão foi encerrada; o mapa recebeu o link da resolução. O [ensaio Android](https://github.com/rhlambertucci/voxlibris/issues/9) permanece aberto para validar a viabilidade móvel com essas referências.

Quais combinações de voz, motor e velocidade nominal o leitor considera agradáveis o suficiente para testar no celular? O ensaio seleciona candidatos; não adota uma arquitetura.

Estado inicial: **aguardando audição humana**. Não há voz aprovada, velocidade aprovada nem critérios de aceitação confirmados. As notas de 1–5 são apoios opcionais à conversa e não constituem regra automática de seleção. O conforto avaliado aqui é apenas inicial.

Na conversa, há também quatro prévias de timbre de 9 segundos em MP3 de 64 kb/s, com corte e fade de 80 ms no final. São apenas atalhos de apresentação; a avaliação usa os trechos completos do player. O corte da prévia não é uma omissão do motor.

Verificação técnica realizada: 20 arquivos completos com hashes conferidos, decodificação MP3 sem erro e WAVs mono/24 kHz finitos, não silenciosos e sem clipping. Duração total: 863,14 segundos. Os 20 áudios também decodificaram no navegador. Player inspecionado em 1280 e 390 pixels, sem transbordamento horizontal; troca de trecho/velocidade e manutenção das notas em memória conferidas. As notas artificiais usadas para conferir os controles foram apagadas ao recarregar; não são avaliações do leitor. Resultado em `verification.json`. O detector estático de interface confundiu cores entre os temas; as cores computadas do tema claro e as combinações declaradas dos dois temas foram conferidas separadamente.

Não foram validados Android, S24 FE, aparelho de 4 GB, RAM móvel, bateria, tempo de primeiro áudio, tela apagada, interrupções, Bluetooth nem geração sustentada. Mesmo uma futura aprovação no computador exige conferir o pacote e o frontend usados no Android. Tamanho de download não representa RAM.

## Método

- Três textos **originais do experimento**, em `corpus.json`: narração, diálogo/emoção e pronúncia/números. Não foram extraídos dos arquivos pessoais em `Livros/`.
- Quatro candidatos iniciais da shortlist: três brasileiros Kokoro v1.0 e Piper Cadu. A identidade A–D é fixa e pode ser revelada no player; não é ensaio clínico cego nem aleatório. Não elimina os demais candidatos por ausência de teste.
- Kokoro: grafo ONNX FP32 da release `model-files-v1.1`, vozes `voices-v1.0.bin`, `kokoro-onnx` 0.6.1, ONNX Runtime 1.31.0 CPU, frontend eSpeak NG `pt-br`.
- Piper: pacote `vits-piper-pt_BR-cadu-medium`, FP32, sherpa-onnx **1.13.8**, frontend eSpeak NG incluído. A versão 2.0.0 avisa que `data_dir` foi descontinuado/ignorado; foi descartada antes da geração de Cadu, em favor da versão documentada na pesquisa.
- Quatro threads por sessão de síntese. Mesmos segmentos textuais para todos; 250 ms de silêncio adicionais após cada segmento. Segmentação fixa pode afetar prosódia; não representa a segmentação final do aplicativo.
- Velocidades nominais 0,90, 1,00 e 1,15 para narração; diálogo e pronúncia em 1,00. Total esperado: **20 arquivos**. Palavras/minuto são calculadas pela contagem simples das palavras separadas por espaço, incluindo pausas.
- Ajuste por ganho constante para alvo RMS de -23 dBFS, limitado pelo pico de -1 dBFS. Arquivos com picos altos podem ficar abaixo do alvo; não é normalização perceptual LUFS. Sem compressor ou equalizador. O ganho aplicado consta no manifesto.
- Fontes brutas preservadas localmente; WAV de comparação mono/PCM16 em 24 kHz; MP3 de 96 kb/s no player. Para dúvida de artefato de compressão, conferir o WAV local.
- Números, siglas e abreviaturas foram entregues literalmente, sem normalização manual. Diferenças de frontend fazem parte da combinação testada. O player não permite alterar a velocidade de reprodução durante a comparação.
- Manifesto com versões, URLs, hashes SHA-256 de modelos, corpus e áudios, durações e tempos de geração. Tempos são do computador, sem protocolo de benchmark ou extrapolação para Android. Os primeiros dois arquivos Kokoro foram gerados antes do downgrade do sherpa; Kokoro e seu frontend permaneceram idênticos.

## Reproduzir no Windows

Pré-requisitos: `uv`, FFmpeg no PATH e internet para instalar dependências/baixar modelos na primeira execução. Downloads de modelos totalizam aproximadamente **421 MB**, mais dependências. Não instala dependências no projeto de produção. Exemplo no PowerShell, a partir da raiz:

```powershell
$voiceEnv = Join-Path $env:LOCALAPPDATA 'VoxLibris/voice-prototype/.venv'
uv venv --python 3.11 $voiceEnv
$voicePython = Join-Path $voiceEnv 'Scripts/python.exe'
uv pip install --python $voicePython -r prototypes/voice-audition/requirements.txt
& $voicePython prototypes/voice-audition/generate.py
```

Modelos ficam em `%LOCALAPPDATA%/VoxLibris/voice-prototype/models`. Áudios ficam nesta pasta de protótipo. Uma nova execução reutiliza arquivos já presentes; para um ensaio novo, use uma cópia limpa da pasta, sem manifesto nem áudios anteriores. Os hashes identificam os downloads usados; não são uma assinatura do produtor. `--build-only` apenas recompõe o HTML a partir dos MP3s locais.

## Proveniência e licenças

Este ramo é descartável e não deve ser integrado à produção. Qualquer distribuição do aplicativo deverá inventariar os componentes escolhidos e preservar seus avisos. Os modelos não são incorporados a este repositório.

- [Kokoro-82M e catálogo brasileiro](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/VOICES.md): pesos Apache-2.0; vozes no repositório do modelo. [Conversão/runtime kokoro-onnx](https://github.com/thewh1teagle/kokoro-onnx): MIT; os downloads concretos estão no manifesto. [ONNX Runtime](https://github.com/microsoft/onnxruntime): MIT.
- [Piper Cadu, pacote e exemplo sherpa](https://k2-fsa.github.io/sherpa/onnx/tts/all/Portuguese/vits-piper-pt_BR-cadu-medium.html): [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/tree/v1.13.8) Apache-2.0; [repositório de vozes](https://huggingface.co/rhasspy/piper-voices/tree/main/pt/pt_BR/cadu/medium) declara MIT, card Cadu declara dataset CC0. Licença do dataset não substitui a verificação dos termos do artefato para distribuição futura.
- [eSpeak NG](https://github.com/espeak-ng/espeak-ng): GPL-3.0-or-later; a licença dos pesos não cobre o frontend. Este ensaio local não decide como distribuir uma futura integração.
- Contexto e inventário anterior: [Vozes locais em português brasileiro no Android](https://github.com/rhlambertucci/voxlibris/blob/e9641063b5221e908649ab1041383be8f8a6fe02/docs/research/tts-ptbr.md).

Nenhum resultado auditivo deve ser registrado sem a fala do leitor. A Issue permanece aberta até a avaliação, definição dos candidatos/velocidades/critérios e autorização humana de encerramento.
