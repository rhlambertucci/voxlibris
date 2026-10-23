# Bancada de escuta — codecs e controle de velocidade

Protótipo descartável da [issue #15](https://github.com/rhlambertucci/voxlibris/issues/15).
Não mede Android, RAM, bateria ou underruns. Serve **apenas** para a escuta humana do leitor.

## O que abrir

Abra `index.html` no Chrome ou Edge com duplo clique. Funciona sem servidor e sem internet.
Se algum player não carregar, os arquivos soltos estão em `audio/`.

Nada aqui revela o que é cada amostra. O mapa está em `manifest.json`; o botão
**Revelar o que é cada código** mostra a resposta no fim da página.

## Antes de ouvir

- Fone de ouvido, o mesmo para todas as amostras.
- Volume fixo. Não ajuste entre amostras: diferença de volume não é diferença de qualidade.
- Ouça o trecho inteiro. Os artefatos de velocidade aparecem no fim das frases, quando o ar acaba.
- Não existe nota de corte. Nenhum resultado é esperado.

## Ordem

1. **Bateria A — codec.** Três codificações do mesmo trecho de diálogo. Uma é a referência sem
   perdas, duas são Opus. Pergunta: alguma delas trai a voz do Alex?
2. **1,15× — método.** Duas amostras de mesmo texto e mesma duração. Em uma o motor sintetizou
   nessa velocidade; na outra o áudio nasceu em 1,0× e foi acelerado.
3. **1,50× — método.** Mesma pergunta.
4. **2,00× — método.** As duas passaram por aceleração, partindo de origens diferentes.
5. **Referência rotulada.** O teto do motor, sem disfarce. Não é concorrente; mostra até onde a
   síntese direta chega.

## O que anotar

Para cada bloco, em uma frase por item:

- Chiado, zumbido, "voz de telefone" ou metalização.
- Consoantes que somem (s, t, d, r final) e sílabas comidas.
- Respiração e pausas: parecem naturais ou atropeladas?
- Ritmo: dá vontade de acelerar, de desacelerar, ou está confortável?
- Se você tivesse que ouvir isso por uma hora, o que cansaria primeiro?

No fim, diga quais amostras **aprova**, quais **rejeita** e por quê.

## O que o áudio revela sobre armazenamento

Medido nesta geração, mono, 24 kHz na saída do motor:

| Formato | kb/s medido | 1 hora | Livro de 10 h |
|---|---|---|---|
| PCM 16-bit | 384 | 173 MB | 1,7 GB |
| Opus 48 kbps | 47,5 | 21,4 MB | 214 MB |
| Opus 32 kbps | 31,9 | 14,4 MB | 144 MB |

A quota aceita de 125–150 MB por livro só cabe com Opus por volta de 32 kbps, e mesmo assim
no limite. Opus 48 kbps estoura a quota em um livro longo.

## Limites desta bancada

- O time-stretch é `ffmpeg atempo`, um WSOLA da mesma família do Sonic do player Android,
  **não** o Sonic exato. Os artefatos podem diferir no aparelho.
- A aprovação do Opus no computador não garante decodificação em tempo real no celular.
- O parâmetro `speed` do Kokoro não entrega a velocidade pedida; as amostras "diretas" foram
  calibradas por duração. A curva está em `manifest.json`, seção `calibration`.
- Trecho curto não comprova conforto em audição longa.

## Como foi gerado

`bench_audio.py`, nesta pasta, com a voz `pm_alex` e os trechos do corpus aprovado
(`long-corpus.json`, capítulos I a III). Loudness: RMS −23 dBFS com teto de pico −1 dBFS,
sem compressor. Todos os relatórios e manifestos em UTF-8.
