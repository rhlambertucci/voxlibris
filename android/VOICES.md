# Vozes locais — #37

Fatia da [Issue #37](https://github.com/rhlambertucci/voxlibris/issues/37), subordinada à [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24). Em Perfil → Vozes offline, o leitor escolhe Alex (principal), Santa (secundária) ou Dora (alternativa feminina), obtém os recursos no próprio celular e gera/ouve um texto fixo. A escolha persiste mesmo antes da instalação. Não exige conta, computador ou internet depois da obtenção. Leitura de livros, preparo integral e reprodução em segundo plano pertencem às próximas fatias.

## Recursos e integração concreta

- Sherpa-ONNX **1.12.32**, AAR oficial obtido pelo Gradle em repositório Ivy restrito ao grupo `com.k2fsa.sherpa`; SHA-256 conferido em `preBuild`: `43450d480eda70de929be82711851e8e91d82ea640f7d2296c1f6526fd792cad`. Não há AAR ou pesos binários no Git. [Release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.32), [fontes fixadas](https://github.com/k2-fsa/sherpa-onnx/tree/5f3dcc1dce87e8a6d16887d516bb35aaca4c23eb).
- **Kokoro 82M v1.0**, pacote oficial `kokoro-multi-lang-v1_0.tar.bz2`, 349.886.476 bytes comprimidos / 401.239.297 bytes de arquivos instalados, 377 arquivos. SHA-256: `60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4`. [Origem do pacote](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), [modelo convertido](https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_0), [modelo original](https://huggingface.co/hexgrad/Kokoro-82M).
- Identificadores do **pacote multilíngue v1.0**: `pm_alex` = 43, `pm_santa` = 44, `pf_dora` = 42. Não confundir com Alex/Dora espanhóis ou Santa inglês. Modelo, `voices.bin`, tokens e eSpeak são únicos e compartilhados. [Mapeamento oficial](https://k2-fsa.github.io/sherpa/onnx/tts/all/Chinese-English/kokoro-multi-lang-v1_0.html).
- API verificada também no bytecode do AAR: `OfflineTtsKokoroModelConfig`, `lang = "pt-br"`, `OfflineTts`, `generateWithCallback`, 54 speakers e 24 kHz. CPU, quatro threads, velocidade de síntese **1,0×**. Instância criada sob demanda fora da thread principal e liberada ao terminar/cancelar. Nenhum serviço externo recebe texto. Media3 ExoPlayer **1.8.0** reproduz WAV privado com foco de áudio e interrupção ao sair da tela/desconectar a saída; não oferece narração contínua de livros nesta fatia. Readium já dependia transitivamente de Media3 1.7.1; a resolução foi alinhada em 1.8.0 e recompilada.
- O callback JNI precisa expor `invoke(float[]): Integer`. Lambdas `invokedynamic` do Kotlin 2.2.10 expõem somente a ponte genérica e abortaram o JNI no S24 FE durante o teste real. `VoiceSampleCallback` explícito, preservado por `@Keep`, mantém a assinatura refletida. O teste Android de síntese é a regressão dessa incompatibilidade; um teste com dublê não a detecta.
- O AAR declara minSdk 21 e inclui arm64-v8a, armeabi-v7a, x86 e x86_64. O aplicativo mantém mínimo 26/alvo 36/JDK 17. Isso não amplia a garantia inicial além do S24 FE Android 16. Não se presumiu equivalência com o protótipo.

Para reproduzir o inventário a partir do pacote oficial já baixado:

```powershell
python tools/voice_inventory.py C:/caminho/kokoro-multi-lang-v1_0.tar.bz2
```

O script confere o hash do arquivo inteiro e gera `app/src/main/assets/voices/kokoro-v1.0.tsv`, com tamanho e SHA-256 de cada arquivo. O build não baixa o modelo; o botão no celular faz isso.

## Persistência, recuperação e privacidade

`LocalVoices` é a fronteira pública de consulta, escolha e obtenção. `VoiceResources` delimita arquivos/download, e `VoiceSelection` delimita a preferência; nenhuma fachada universal de testes foi criada. Configuração de voz não exige tabela ou migração Room e não modifica acervo, avaliações, perfil ou ponto de leitura.

Arquivos privados separados:

- `files/documents/`: documentos existentes do leitor, preservados.
- `files/voice-resources/`: instalação compartilhada, ponteiro atômico e staging temporário.
- `files/settings/local-voice`: preferência atômica ALEX/SANTA/DORA, Alex como padrão na ausência do arquivo.
- `files/audio/voice-samples/`: WAVs regeneráveis, separados dos recursos e documentos. Não são o futuro cache canônico de livros.

Download HTTPS público somente após ação explícita, com redirecionamentos restritos ao GitHub/CDN oficial, até cinco saltos e timeouts de 20 s. Nenhum cookie, credencial, perfil ou trecho é anexado. Falhas não provocam novas tentativas automáticas. O telefone ainda apresenta ao fornecedor os metadados normais da conexão; não há promessa de anonimato.

A instalação reserva aproximadamente 800 MB antes de começar (arquivo comprimido + extração + margem). Confere tamanho/hash do pacote, rejeita links, caminhos fora da pasta, entradas inesperadas/duplicadas, arquivos faltantes e divergências de tamanho/hash. Só após validar tudo publica um novo diretório mediante troca atômica do ponteiro; o diretório anterior permanece durante a operação. Uma instalação válida dispensa rede e não é substituída ao tocar novamente em obter. Consulta/verificação lê hashes reais, inclusive para detectar corrupção com o mesmo tamanho. Não remove documentos para liberar espaço.

Cancelamento, rede interrompida, pacote inválido e falha de gravação preservam a preferência e a instalação publicada. Staging da tentativa é removido; encerramento abrupto pode deixar staging ou diretório extraído ainda não publicado. A reabertura/verificação e a próxima obtenção recolhem ambos antes de reservar espaço, preservando o diretório apontado por `current`. Exclusão mútua por pasta entre instâncias de armazenamento impede que uma consulta remova um download em andamento; temporários não removidos continuam contabilizados. A nova tentativa reinicia o download de 350 MB; **não há retomada parcial do download**. Sair da tela ou colocar o app em segundo plano cancela obtenção/síntese; o texto avisa para manter a tela aberta. Cancelamento espera o retorno da leitura HTTP em curso ou da etapa nativa em curso; não promete interrupção instantânea. Arquivo de seleção ilegível oferece escolher novamente, sem apagar outros dados.

## Licenças e dependências

Conferidas em 27/10/2026. Sherpa-ONNX e Kokoro usam Apache-2.0; ONNX Runtime usa MIT. **O motor inclui eSpeak NG e seus dados, GPL-3.0-or-later**: não considerar o conjunto apenas Apache. A receita fixa [este eSpeak NG](https://github.com/csukuangfj/espeak-ng/tree/f6fed6c58b5e0998b8e68c6610125e2d07d595a7). Licenças integrais, atribuições e referências de fontes acompanham o APK em `assets/voice-notices/`, acessíveis em Perfil → Sobre as vozes e licenças. A licença do modelo também permanece na instalação.

O APK de desenvolvimento é para avaliação pessoal. Antes de distribuir uma release, preparar o código-fonte correspondente completo do conjunto distribuído, receitas, dependências e avisos exigidos pela GPL e demais licenças; links de upstream e os avisos deste desenvolvimento não são uma declaração de cumprimento integral de uma distribuição futura. Esta fatia não escolhe uma licença global para o repositório nem publica uma release.

Commons Compress 1.28.0 (TAR/bzip2), Commons IO 2.20.0, Commons Lang 3.18.0, Commons Codec 1.19.0 e Media3 1.8.0: Apache-2.0. Consulta ao OSV das cinco coordenadas Maven diretas/transitivas novas mais relevantes retornou zero registros conhecidos nesta execução. Isso depende da cobertura e não certifica ausência de vulnerabilidades; o código nativo do AAR não foi certificado por essa consulta.

## Verificações

`LocalVoicesTest` exercita escolha/padrão/reabertura e falha/nova tentativa com dublês de armazenamento. `VoiceFilesTest` usa TAR/bzip2 e arquivos reais em diretório temporário pelos casos de uso: instalação/reabertura, seleção, pacote inválido, interrupção, offline, cancelamento, falta de espaço, pasta indisponível, corrupção do mesmo tamanho, reparo e reabertura/nova tentativa após interrupção antes/depois de publicar os recursos. Esses testes JVM não comprovam integração nativa/Android.

`VoicesUiTest` usa Compose e arquivos Android reais isolados, HTTP controlado para falhar sem rede externa, Papel/Noturno e fonte 130%: seleção, indisponibilidade da amostra, falha recuperável, reabertura e avisos/licenças. Seu segundo percurso é opt-in: usa os recursos instalados, seleciona/gera/reproduz cada voz no Media3 até o fim e restaura a seleção anterior. `VoiceIntegrationTest` é opt-in e usa pacote oficial + motor nativo reais: instalação no telefone e geração separada das três vozes. O teste de síntese injeta uma fronteira de download que falha caso seja usada. Resultados e WAVs ficam em `Android/data/br.com.voxlibris/files/qa/voices/` com identificação de aparelho, duração e tempo de geração; não declarar aprovação auditiva a partir do teste.

Execução de 27/10/2026: **93 testes JVM passaram; lint sem erros (19 avisos)**. No **S24 FE SM-S721B / Android 16 API 36 / arm64-v8a**, o download público e a instalação verificaram os 377 arquivos; a geração das três vozes passou em modo avião com `Active default network: none`. A integração de interface passou nos dois percursos, incluindo reprodução local completa das três vozes em modo avião; rede original restaurada após os ensaios. As amostras têm aproximadamente sete segundos, e o tempo de geração inclui verificação dos arquivos e carga do motor: isso não mede latência até o primeiro áudio nem certifica as metas da futura narração.

O leitor **aceitou individualmente as três amostras curtas** nesta sessão; o detalhe da saída de áudio usada ainda aguarda informação. Não houve transferência da aprovação contínua histórica de Alex para Santa/Dora, teste prolongado ou promessa de pronúncia perfeita. Registro estruturado em [qa/voices-s24fe-20261027.json](qa/voices-s24fe-20261027.json); os campos `physicalAcceptance/listeningAcceptance: false` dentro do resultado bruto significam que o teste automático não concede aceite humano, separado no campo `listening` do registro.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w -e class br.com.voxlibris.VoicesUiTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
# Adicione -e voicesLive true ao comando acima para incluir reprodução real das três vozes.
# Opt-in: baixa 350 MB se os recursos não estiverem disponíveis.
adb -s <serial> shell am instrument -w -e voicesLive true -e class 'br.com.voxlibris.VoiceIntegrationTest#downloadVerifiedResources' br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
# Depois da instalação, testar sem rede; restaurar o estado de conexão original após o ensaio.
adb -s <serial> shell am instrument -w -e voicesLive true -e class 'br.com.voxlibris.VoiceIntegrationTest#generateThreeOfflineSamples' br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> pull /sdcard/Android/data/br.com.voxlibris/files/qa/voices <pasta-local>
```

Aceite humano: em Perfil, escolher cada voz e tocar Ouvir; conferir inteligibilidade, palavras omitidas/repetidas, pausas, ruído, início/fim e conforto com saída/volume anotados. Encerrar/reabrir para conferir a seleção e repetir em modo avião. Alex, Santa e Dora precisam de avaliação própria; não transferir o aceite de leitura prolongada de Alex dos protótipos. A amostra curta não certifica pronúncia de nomes, números, palavras estrangeiras ou conforto em livro completo. Voz silenciosa ou insatisfatória deve ser registrada e revista antes de fechar o aceite, preservando recursos e dados.
