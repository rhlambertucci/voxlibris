# Narração Android — experimento descartável

Experimento para [Validar narração offline e reprodução em Android com 4 GB](https://github.com/rhlambertucci/voxlibris/issues/9), no [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1). Branch `prototype/android-s24fe`. Não integrar em produção.

## Pergunta e escopo confirmado

Kokoro FP32 com Alex, Santa e Dora consegue narrar de forma utilizável no **S24 FE físico**, com geração contínua, tela apagada, retomada manual e Bluetooth? O leitor limitou esta rodada ao S24 FE e confirmou os [critérios do ensaio](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6371428957). Aparelhos de 4 GB não são testados nem considerados comprovados. O alvo mais amplo do mapa não foi removido silenciosamente.

Este é um APK de medição com texto literário fixo, sem importador EPUB/PDF, biblioteca, recomendações ou arquitetura definitiva. Um emulador Windows pode ajudar a verificar funções; não reproduz CPU, rádio Bluetooth, temperatura, bateria ou regras Samsung do aparelho. Não se deve usar o desempenho do computador como resultado Android.

## Compilar e instalar

Windows, PowerShell, JDK 17 e Python com NumPy. No ambiente desta sessão, usar o Python já existente do ensaio de voz:

```powershell
$androidPython = Join-Path $env:LOCALAPPDATA 'VoxLibris/voice-prototype/.venv/Scripts/python.exe'
& $androidPython prototypes/android-s24fe/bootstrap.py prepare
& $androidPython prototypes/android-s24fe/bootstrap.py build
& $androidPython prototypes/android-s24fe/device.py install
& $androidPython prototypes/android-s24fe/device.py prepare
```

`prepare` baixa ferramentas oficiais em `%LOCALAPPDATA%/VoxLibris/android-experiment`, sem editar o PATH global; instala SDK 35, ferramentas de compilação e ADB. Primeira preparação requer internet, aceita as licenças do SDK e baixa aproximadamente 690 MB de arquivos principais, além dos componentes do SDK/Gradle. Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, sherpa-onnx 1.13.8. O AGP também pode instalar sua versão padrão de Build Tools 34.0.0. Os hashes e as URLs concretas estão em `inputs.json`. Dependências e assets grandes ficam ignorados pelo Git. O APK de debug fica em `app/build/outputs/apk/debug/app-debug.apk` e é assinado pela chave de debug local.

O ADB deve listar exatamente um aparelho físico, com modelo da família `SM-S721`. Habilitar depuração USB e aceitar a autorização no celular; não é necessário root. A ferramenta não altera configurações globais de rede/bateria. `install` instala somente `org.voxlibris.experiment` e concede notificação para seus controles de mídia. O protótipo tem identidade e armazenamento próprios.

## Usar no aparelho

O [roteiro do carro e retomada](CAR-TEST.md) reúne os cenários físicos, separados dos ensaios contínuos de duração.

1. Abrir **VoxLibris • Ensaio**. Tocar **Preparar arquivos locais** uma vez; a cópia local dos recursos fica fora da medição de primeiro áudio.
2. Escolher Alex, Santa ou Dora e executar **Ensaio curto**. Ouvir os dois exemplos agrupados da referência. Conferir sotaque, identidade percebida, finais de frases, omissões, repetições e os pontos “Sucedeu, porém…” e “São muito bonitos”. O agente não aprova naturalidade pelo leitor.
3. Para tentativa fria, usar **Descarregar motor**; para quente, **Carregar motor**. Fria significa motor descarregado, não cache de disco frio. Reiniciar o processo é uma condição adicional separada. Repetir tentativas em condições anotadas.
4. Executar **30 min · referência 1,15**. O player fica em 1×; somente a síntese usa 1,15. Executar depois **10 min · reprodução 2×**, que usa síntese 1,00 e reprodução 2× com altura preservada. Não há multiplicação 1,15 × 2. As escalas dos dois métodos não são consideradas auditivamente equivalentes antes da avaliação.
5. Para ensaio offline, após a preparação desligar dados móveis e Wi-Fi no aparelho. Modo avião é uma opção, reativando Bluetooth se necessário. O APK não declara permissão `INTERNET`, mas a configuração física de conectividade deve ser anotada. USB não faz a síntese no computador.
6. Apagar a tela durante a sessão e conferir que a geração prossegue. Registrar rede, carregamento USB, economia de energia e outras condições. Medições com USB carregando não demonstram consumo de bateria sem carregador.
7. Com carro parado, testar controles Bluetooth, ligação/interrupção, desconexão e reconexão. Esperado: pausar, não transferir a narração para o alto-falante e retomar somente por comando. Foco de áudio, aviso de saída ruidosa e remoção do dispositivo provocam pausa; o comportamento físico e qualquer vazamento de áudio precisam ser verificados. A reconexão não dispara retomada.
8. Conferir **Pausar/Retomar**, encerrar e usar **Retomar ponto salvo após reabrir**. O ponto salvo se baseia nos frames reproduzidos, não no texto apenas sintetizado. Em morte de processo pode haver repetição desde a última amostragem, de aproximadamente 2 s; não declarar recuperação exata sem ensaio. Regenerar o trecho pode variar ligeiramente entre execuções.
9. Tocar **Exportar registros** ou coletar por USB. Uma sessão terminada não recebe aprovação automática.

Atalhos USB (atividades curtas também entram nos logs e não substituem os ensaios de 30/10 min):

```powershell
& $androidPython prototypes/android-s24fe/device.py status
& $androidPython prototypes/android-s24fe/device.py start --mode short
& $androidPython prototypes/android-s24fe/device.py start --mode reference --seconds 30
& $androidPython prototypes/android-s24fe/device.py pause
& $androidPython prototypes/android-s24fe/device.py resume
& $androidPython prototypes/android-s24fe/device.py collect
```

## Método e limites

- **Vozes:** o grafo e o bundle concretos têm **54** vozes, embora a página do pacote descreva 53. O metadado do grafo foi conferido, incluindo `pm_alex` 43, `pm_santa` 44 e `pf_dora` 42. As três matrizes são idênticas, elemento a elemento, ao bundle do experimento anterior. Isso não prova equivalência de áudio: frontend sherpa/eSpeak, preparação e conversão diferem de `kokoro-onnx` no computador.
- **Precisão/configuração:** grafo FP32, CPU com quatro threads, `pt-br` explícito, 24 kHz mono float32. Sem léxico inglês forçado, quantização ou download durante a narração. Pausas do motor preservadas com `silenceScale=1`; não se inserem 250 ms adicionais por chamada. Não há cache de PCM para mascarar velocidade de síntese.
- **Corpus:** capítulos I–III de Dom Casmurro, de Machado de Assis, já extraídos no ensaio anterior. O corpus está em `app/src/main/assets/corpus.json`. `prepare_corpus.py` verifica a identidade integral do texto após agrupamento: preserva parágrafos de até 650 caracteres, divide os maiores no final de frases e dá contexto a segmentos curtos. Não corta em vírgulas. Limites internos do frontend e fidelidade da fala ainda precisam de conferência auditiva. O corpus se repete com nova síntese até completar a duração; isso mede sustentação sobre texto repetido, não todos os livros possíveis.
- **Fila:** no máximo dois trechos sintetizados aguardando reprodução, um em geração e um em reprodução. Cada resultado é limitado a 90 s; exceder o limite interrompe o teste com erro, sem truncar o texto silenciosamente. Limite do PCM dos quatro trechos: até 34.560.000 bytes, além das cópias temporárias/JNI e dos buffers nativos. Não é limite da memória total do processo.
- **Antecedência na versão 0.2:** o produtor pode manter o próximo resultado aguardando vaga enquanto dois trechos já estão na fila. A trava de capacidade fica depois da inferência. A sequência USB `device.py start --mode continuity-probe` verifica com síntese real o padrão de fila curta antes de um trecho longo que provocou falta de áudio na versão 0.1. Os resultados das versões são mantidos separados; a sequência curta não substitui os ensaios completos.
- **Tempo inicial:** do comando da Activity, em relógio monotônico, à apresentação estimada do primeiro frame acima de amplitude 0,002. Preferência por timestamp de `AudioTrack`, com fallback para posição observada. Isso inclui carga/síntese quando aplicável e fila de controle. **Não mede chegada acústica ao ouvido nem latência completa do rádio Bluetooth**; as metas de áudio audível de 5 s/2 s exigem confirmação física, e o log explicita `acoustic_measurement=false`. Preparação dos arquivos é pré-condição separada.
- **Continuidade:** logs de `AudioTrack.underrunCount`, esvaziamento observado da alimentação e tempos/RTF por trecho. RTF é tempo de geração/duração efetiva do áudio. Em reprodução 2×, precisa ficar sustentadamente abaixo de 0,5, com margem e fila adequada. RTF médio sozinho não prova ausência de pausas. Início/fim, pausas voluntárias e silêncio do texto devem ser distinguidos de falhas de alimentação na análise.
- **Memória:** PSS, RSS, heap Java, alocação nativa, RAM disponível e `VmHWM` amostrados a cada 2 s, inclusive durante a carga quando a amostragem alcança a etapa. Picos amostrados podem perder transientes; `VmHWM` é pico do processo, não isolado da sessão. Não se deduz RAM pelo tamanho do download. Sem teto numérico de RAM acordado. A instrumentação tem custo e não equivale a um perfil de produção sem instrumentação.
- **Retomada:** `AudioTrack.pause` mantém o buffer durante interrupção; reconexão não inicia reprodução. Ponto de recuperação em preferências do protótipo, atualizado por amostragem. Nenhum dado da biblioteca pessoal é lido ou modificado.
- **Tela apagada:** serviço de mídia em primeiro plano, sessão/notificação e wake lock parcial somente durante reprodução. Comportamento Samsung e térmico precisam de teste físico. Sem alterar automaticamente exclusões de bateria.
- **Registros:** JSONL local, sem envio de telemetria. `device.py collect` salva cópias em `evidence/local/`, ignorado pelo Git. Não publica serial. Logs incluem texto do corpus, versões, condições e medições. Evidência validada para publicação deverá ser separada desses arquivos locais.

## Proveniência e fontes

`inputs.json` identifica downloads, hashes e identidade dos vetores. `host-compatibility.json` é somente uma verificação de execução **Windows** do pacote com `pt-br`, sem aprovação auditiva ou comprovação móvel. Os documentos do ensaio anterior continuam como referências.

- [sherpa-onnx 1.13.8: release Android/AAR](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.13.8), [API Kotlin TTS](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.8/sherpa-onnx/kotlin-api/Tts.kt), [frontend Kokoro](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.8/sherpa-onnx/csrc/kokoro-multi-lang-lexicon.cc).
- [Kokoro e catálogo de vozes](https://huggingface.co/hexgrad/Kokoro-82M/blob/main/VOICES.md), [pacote sherpa e advertência do exemplo inglês/chinês](https://k2-fsa.github.io/sherpa/onnx/tts/pretrained_models/kokoro.html).
- [Android: foco de áudio](https://developer.android.com/media/optimize/audio-focus), [AudioTrack](https://developer.android.com/reference/android/media/AudioTrack), [serviços de mídia](https://developer.android.com/develop/background-work/services/fgs/service-types#media), [dispositivo físico](https://developer.android.com/studio/run/device), [emulador](https://developer.android.com/studio/run/emulator), [compatibilidade AGP 8.7](https://developer.android.com/build/releases/past-releases/agp-8-7-0-release-notes).

Código sherpa Apache-2.0, ONNX Runtime MIT, pesos Kokoro Apache-2.0 e frontend eSpeak NG GPL-3.0-or-later têm licenças próprias. Os avisos do pacote estão nos assets locais. Este ensaio pessoal não decide a estratégia de distribuição/licenciamento do aplicativo futuro. Não disponibilizar um APK de produção antes de inventariar seus componentes e obrigações.

**Estado:** medição encerrada com [resolução aprovada pelo leitor](https://github.com/rhlambertucci/voxlibris/issues/9#issuecomment-6373684311). APK 0.2 instalado; sessão de 30 min concluída sem falta de áudio registrada e com conforto confirmado. Cenários de carro/Bluetooth e ligação foram confirmados pelo leitor; recuperação do ponto após reabrir o processo foi conferida tecnicamente e na audição. As metas de latência não foram atingidas, a configuração FP32 testada não sustentou 2× e houve espera após uma retomada parcial. Ver [resultados e limites](RESULTS.md). A [investigação de Kokoro otimizado](https://github.com/rhlambertucci/voxlibris/issues/14) continua essas questões, preservando os requisitos.
