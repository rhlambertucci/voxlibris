# Leitura de EPUB/PDF e narração em segundo plano no Android

Pesquisa para [Investigar leitura de EPUB e PDF com narração em segundo plano no Android](https://github.com/rhlambertucci/voxlibris/issues/4), vinculada ao [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1).

**Data de consulta: 23/10/2026.** Pesquisa documental e inspeção remota de código; nenhum aplicativo foi compilado ou executado, nenhum arquivo de livro foi processado e nenhuma medição de desempenho ou audição foi realizada. As datas de versões abaixo são datas publicadas pelos mantenedores; páginas sem data indicada têm apenas a data de consulta acima.

## Resposta à pergunta

Existem componentes abertos para importar, guardar e exibir EPUB/PDF e alimentar TTS no Android, mas não foi comprovada uma solução integrada que satisfaça todos os requisitos do VoxLibris em aparelhos de 4 GB. EPUB oferece uma sequência editorial explícita; PDF exige mais cuidado para transformar texto posicionado graficamente em uma narrativa. Exibir PDF não comprova extração adequada para voz.

As alternativas documentadas incluem Readium Kotlin para EPUB e navegação; PdfRenderer, PdfiumAndroidKt, PdfBox-Android e MuPDF para diferentes partes do caminho de PDF; e foliate-js ou EPUB.js com PDF.js em uma camada web. Flutter dispõe de plugins de áudio em segundo plano e de um exemplo aberto de leitor integrado, o Anx Reader. Essas opções são comparadas abaixo, sem escolha de arquitetura ou voz.

No Android, narração contínua requer integração com o ciclo de vida de mídia, foco de áudio, interrupções e persistência própria do aplicativo. Uma interface multiplataforma não elimina essas exigências. Bluetooth convencional usa a saída de mídia do sistema; compatibilidade com o carro concreto e seus botões permanece sem teste.

### Como interpretar as evidências

- **Documentação:** suporte declarado pelo responsável pela API/projeto; não equivale a validação do VoxLibris.
- **Código:** recurso ou comportamento observado em uma revisão identificada; não equivale a teste de execução.
- **Inferência:** consequência técnica ou proposta de ensaio a verificar, explicitamente indicada.
- **Medição:** não há resultados medidos neste relatório. Afirmações qualitativas de desempenho dos mantenedores não foram convertidas em números ou garantias.

O contexto permanece: aplicativo pessoal sem login, funcionamento independente do computador, EPUB/PDF com texto, sem OCR, narração offline após disponibilização dos recursos no celular. Biblioteca e recomendações online continuam obrigatórias, mas sua implementação e a escolha do motor/voz não são objeto desta pesquisa. Android Auto não é requisito.

## 1. Importação e armazenamento no celular

**Documentação.** O Storage Access Framework permite selecionar documentos pelo seletor do Android desde API 19, sem permissão ampla de armazenamento. `ACTION_OPEN_DOCUMENT` entrega uma URI; `takePersistableUriPermission` pode conservar o acesso após reinício. A concessão não garante acesso se o documento for movido ou excluído. O provedor pode ser local ou de nuvem, portanto uma URI selecionada não comprova disponibilidade offline. [Android: documentos e arquivos](https://developer.android.com/training/data-storage/shared/documents-files).

Há duas possibilidades a comparar, não uma decisão tomada:

- **Manter referência à URI:** evita uma segunda cópia, mas depende do provedor, da concessão e da disponibilidade do arquivo. **Inferência:** é necessário verificar acesso sem internet, tratar perda de acesso e oferecer reassociação.
- **Importar cópia para armazenamento persistente do aplicativo:** permite controlar a disponibilidade local e usar acesso aleatório, com custo adicional de disco. Diretórios internos não exigem permissão de armazenamento; arquivos próprios são removidos na desinstalação. Cache pode ser removido pelo sistema e não deve ser a única cópia de um livro que se promete manter offline. [Android: armazenamento específico do aplicativo](https://developer.android.com/training/data-storage/app-specific).

**Inferência de integração:** copiar por fluxo para arquivo temporário, verificar espaço/tamanho e só registrar a importação como concluída após validar o arquivo evita tratar uma cópia incompleta como livro disponível. Limites de tamanho e de expansão de ZIP precisam de ensaio e política explícita; não há teto seguro em MB demonstrado aqui. EPUB é um contêiner e seu tamanho comprimido não representa necessariamente seu custo em memória.

O catálogo deve poder existir sem arquivo, conforme a premissa do mapa. **Implicação, não modelo de dados aprovado:** ausência/remoção do arquivo não deveria apagar o cadastro, avaliação ou vínculos com coleções. A identidade do livro e a identidade da edição/arquivo precisam ser distinguíveis para não aplicar uma posição antiga a outro conteúdo. Nenhuma dessas relações é fornecida automaticamente por uma biblioteca de renderização.

## 2. EPUB: exibir e obter texto em sequência

**Documentação normativa.** O `spine` do EPUB declara a ordem padrão de leitura, com distinção entre conteúdo linear e auxiliar. Isso oferece uma base melhor que concatenar arquivos pelo nome ou percorrer apenas o sumário. Ainda é necessário interpretar a estrutura de cada documento, notas, títulos e conteúdo auxiliar. EPUB de layout fixo pode conter texto, mas sua apresentação visual não garante uma sequência narrativa adequada. [W3C EPUB 3.3, recomendação de 13/01/2026, seção spine](https://www.w3.org/TR/2026/REC-epub-33-20260113/#sec-spine-elem).

### Readium Kotlin, integração Android

**Documentação.** A versão estável consultada é [3.4.0, publicada em 11/09/2026](https://github.com/readium/kotlin-toolkit/releases/tag/3.4.0). A [matriz oficial](https://readium.org/kotlin-toolkit/3.4.0/) indica EPUB 2/3, paginação, busca, destaque e TTS para EPUB refluível e fixo; para PDF indica exibição, mas TTS ainda como recurso desejado. A mesma página informa `minSdk 24` para 3.4.0, enquanto versões anteriores têm mínimos diferentes. Não confundir `compileSdk` com a versão mínima executável. A [licença do toolkit](https://github.com/readium/kotlin-toolkit/blob/1b1f6b308a7b6f968b2bf1e66c84912879466f75/LICENSE) é BSD-3-Clause; adaptadores e dependências têm licenças próprias.

**Documentação.** O `ContentService` fornece elementos semânticos e localizadores; pode iniciar de um `Locator` e iterar por conteúdo. O próprio guia classifica a API como experimental e incompleta. A operação `content.text()` para o livro inteiro é descrita como cara. [Readium 3.4.0: extração de conteúdo](https://readium.org/kotlin-toolkit/3.4.0/guides/content/).

**Documentação.** O navegador TTS usa o motor Android, admite motor personalizado, idioma, voz, velocidade e sincronização com navegação visual. Não exige manter o fragmento visual EPUB aberto. Essas capacidades não garantem que uma voz local pt-BR esteja instalada, aprovada ou rápida no aparelho. [Readium 3.4.0: TTS](https://readium.org/kotlin-toolkit/3.4.0/guides/tts/).

**Limite:** Readium organiza publicação, navegação e parte da integração de mídia; o aplicativo continua responsável por importação, catálogo, persistência, serviço e tratamento de falhas. Os novos navegadores Compose são apresentados como alpha na documentação consultada; não se deve assumir que todos os navegadores têm maturidade equivalente. Não houve ensaio de EPUB de capítulos enormes ou layout fixo.

### Camada web: foliate-js ou EPUB.js

**Documentação/código.** [foliate-js, revisão de 01/05/2026](https://github.com/johnfactotum/foliate-js/blob/78914aef4466eb960965702401634c2cb348e9b1/README.md), é JavaScript, MIT, com seções carregáveis/descarregáveis e EPUB CFI. O módulo TTS produz SSML; não produz a saída de voz. O projeto alerta que a biblioteca não é estável, não possui release e pode mudar a API; PDF é experimental e depende de PDF.js. A paginação CSS também tem limitações documentadas. A indicação de não precisar carregar o arquivo inteiro não é benchmark de consumo no Android.

**Documentação/código.** [EPUB.js](https://github.com/futurepress/epub.js/blob/eee359d0790002115a1156a9833c54f4bcd44c1d/README.md) faz parsing/renderização EPUB e expõe hooks de capítulos e conteúdo; seu [package.json](https://github.com/futurepress/epub.js/blob/eee359d0790002115a1156a9833c54f4bcd44c1d/package.json) declara 0.3.93 e BSD-2-Clause, confirmada no arquivo [license](https://github.com/futurepress/epub.js/blob/eee359d0790002115a1156a9833c54f4bcd44c1d/license). Não é um leitor PDF nem um serviço Android de TTS. Extrair DOM na ordem do spine, segmentar texto e transportar posição/áudio para o Android seriam trabalho de integração.

**Documentação e inferência de segurança:** EPUB pode conter scripts. EPUB.js os desabilita por padrão e alerta que habilitá-los prejudica o sandbox. foliate-js exige proteção por CSP ou bloqueio equivalente. Ao hospedar livros em WebView com ponte nativa, conteúdo do livro não pode ganhar acesso privilegiado à ponte. Nada foi implementado ou auditado aqui.

## 3. PDF: motores e limites da ordem de leitura

**Documentação.** A [FAQ do Apache PDFBox 3](https://pdfbox.apache.org/3.0/faq.html) explica que a ordem no fluxo PDF pode diferir da visual; ordenar por posição melhora certos casos, mas PDF é um formato gráfico. Texto pode ter codificação sem mapeamento Unicode útil. **Inferência:** existir seleção de texto não garante narrativa correta em colunas, rodapés, caixas laterais ou fontes problemáticas. Esta explicação do formato não significa que o port Android implemente a API PDFBox 3.

### PdfRenderer do Android

**Documentação.** `PdfRenderer` existe desde API 21 para renderização. Precisa de descritor com acesso aleatório; construtor pode demorar e deve sair da thread de interface. A documentação recomenda isolamento para arquivos não confiáveis. O construtor com `LoadParams`, inclusive senha, é API 35. [Referência PdfRenderer](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer).

**Documentação.** `Page.getTextContents()` foi acrescentado na API 35 e retorna conteúdo ordenado da esquerda para a direita e de cima para baixo, sem adaptação da ordem ao idioma/localidade. [Referência Page](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page#getTextContents()). **Inferência:** pode alimentar TTS em Android 15+, mas essa ordenação geométrica não é uma garantia semântica para duas colunas ou notas. Renderização em versões anteriores não fornece esse mesmo método. Uma estratégia que dependa somente dessa extração reduz o alcance de versões; alternativas e eventuais backports precisam ser verificados por artefato.

É API do sistema, sem incluir um motor PDF externo no APK por esse caminho. Não cobre EPUB, catálogo, política de limpeza nem narração em segundo plano.

### PDFium e PdfiumAndroidKt

**Código.** [PdfiumAndroidKt 2.0.3, publicado em 26/07/2026](https://github.com/johngray1965/PdfiumAndroidKt/releases/tag/2.0.3), oferece bindings Android de PDFium; [PdfTextPage](https://github.com/johngray1965/PdfiumAndroidKt/blob/2.0.3/pdfiumandroid/src/main/java/io/legere/pdfiumandroid/PdfTextPage.kt) expõe texto por intervalo, caixas de caracteres e coordenadas. O wrapper é Apache-2.0, com avisos BSD de PDFium no [LICENSE](https://github.com/johngray1965/PdfiumAndroidKt/blob/2.0.3/LICENSE). Não fornece interface de leitura nem política narrativa pronta.

**Divergência verificável:** a descrição do repositório anuncia API 21+, mas o [build.gradle.kts de 2.0.3](https://github.com/johngray1965/PdfiumAndroidKt/blob/2.0.3/pdfiumandroid/build.gradle.kts) fixa `minSdk = 24`. Para essa revisão, não anunciar suporte a Android 5 com base na descrição. A compatibilidade do artefato final ainda deve ser confirmada no manifesto/dependências resolvidas e no aparelho.

**Documentação.** O [README](https://github.com/johngray1965/PdfiumAndroidKt/blob/2.0.3/README.md) alerta para o custo de abrir documentos/páginas e para conversões temporárias de bitmap. São observações do mantenedor, sem métricas móveis transferíveis ao VoxLibris. **Inferência:** extrair por página e manter um conjunto limitado de objetos abertos é candidato a ensaio; abrir todas as páginas antecipadamente também pode elevar memória.

### PdfBox-Android

**Documentação/código.** O port [TomRoush/PdfBox-Android](https://github.com/TomRoush/PdfBox-Android/blob/acf64258dd2ce575fea8ac4e51f57cca7f4945d7/README.md) declara Apache-2.0, base PDFBox 2.0.27 e API 19 para funcionalidade completa. Possui extração e renderização, mas não uma experiência de leitor/TTS pronta. A revisão mais recente retornada pela API na consulta é de 29/12/2023; a [lista de releases](https://github.com/TomRoush/PdfBox-Android/releases) mantém 2.0.27.0 como latest. Essa idade merece avaliação de manutenção e correções; não é prova, por si só, de inviabilidade ou vulnerabilidade.

**Inferência:** pode ser avaliado para extração com análise posicional e renderização separada. O comportamento de arquivos grandes, fontes, dependências opcionais e memória precisa ser medido no port Android. Não copiar instruções de PDFBox 3 desktop presumindo compatibilidade com esse port 2.x.

### MuPDF

**Código.** MuPDF tem bindings Java/JNI e extração estruturada: [StructuredText.java, revisão de 23/10/2026](https://github.com/ArtifexSoftware/mupdf/blob/5815de0afaeaaf8abe050fe3d8fd92de5f1ae440/platform/java/src/com/artifex/mupdf/fitz/StructuredText.java) expõe texto, HTML/JSON, blocos, linhas e caracteres com geometria. O [cabeçalho de extração](https://github.com/ArtifexSoftware/mupdf/blob/5815de0afaeaaf8abe050fe3d8fd92de5f1ae440/include/mupdf/fitz/structured-text.h) documenta deshifenização, segmentação e detecção de parágrafos, com limites; são recursos heurísticos, não garantia universal da ordem de leitura. Há motor para PDF e ebooks, mas não comprovação de equivalência editorial do EPUB com os outros navegadores.

**Documentação.** O projeto oferece AGPL-3.0-or-later ou licença comercial. Seu [guia Android](https://github.com/ArtifexSoftware/mupdf/blob/5815de0afaeaaf8abe050fe3d8fd92de5f1ae440/docs/guide/using-with-android.md) descreve integração e obrigações de licenciamento, mas ainda contém exemplos com API 16, versão 1.15 e JCenter. Esses exemplos antigos não estabelecem o mínimo Android dos binários atuais. A versão/artefato e suas licenças transitivas precisam de conferência antes de eventual adoção; nenhuma contratação é necessária para esta pesquisa.

### PDF.js na camada web

**Documentação/código.** [PDF.js, Apache-2.0](https://github.com/mozilla/pdf.js), renderiza PDF e fornece `getTextContent`, `streamTextContent`, geometria e `getStructTree` quando existe árvore estrutural. Também tem parâmetros de senha, workers, limpeza e carregamento por intervalos. [API oficial](https://mozilla.github.io/pdf.js/api/draft/api.js.html). **Inferência:** é um candidato multiplataforma para texto/renderização, com reconstrução de ordem, mapeamento para destaque e integração Android ainda necessários. O worker ajuda a separar trabalho da interface; não comprova consumo baixo nem funcionamento de áudio com WebView suspensa. O adaptador PDF experimental do foliate-js não deve ser confundido com toda a maturidade do motor PDF.js.

### Readium exibindo PDF

**Documentação/código.** O [guia PDF](https://readium.org/kotlin-toolkit/3.4.0/guides/pdf/) usa adaptadores de motores externos, incluindo PDFium e um comercial. O [PdfParser de 3.4.0](https://github.com/readium/kotlin-toolkit/blob/1b1f6b308a7b6f968b2bf1e66c84912879466f75/readium/streamer/src/main/java/org/readium/r2/streamer/parser/pdf/PdfParser.kt) configura posições, capa e cache; não instala ali um serviço de conteúdo textual. Isso é consistente com a matriz que não declara TTS PDF implementado. Concluir que basta ativar o adaptador para narrar PDF seria incorreto. Um extrator e sua integração com locators/TTS ainda precisariam ser construídos e testados.

O adaptador inclui componentes de AndroidPdfViewer; seu histórico, artefatos nativos e licenças precisam ser auditados na resolução real. O [diretório do adaptador 3.4.0](https://github.com/readium/kotlin-toolkit/tree/1b1f6b308a7b6f968b2bf1e66c84912879466f75/readium/adapters/pdfium) permite conferir esses componentes. Um README que anuncia correção de compatibilidade não valida automaticamente o binário transitivo usado pelo VoxLibris.

## 4. Alternativas nativas e multiplataforma

**Android nativo/Kotlin:** Readium oferece mais integração documental EPUB/TTS/locators; um caminho PDF pode usar os motores anteriores. Evita uma ponte Flutter/JavaScript para operações Android, mas ainda exige serviço, persistência e integração PDF. Não há medição que demonstre ser mais econômico ou rápido no conjunto final.

**Flutter com componentes de leitura:** pode combinar renderer web ou plugin nativo com integração de mídia. [audio_service 0.18.19](https://pub.dev/packages/audio_service), MIT, documenta áudio com tela apagada, notificação, controles e leitores TTS; envolve o código de áudio fornecido pelo aplicativo. [audio_session 0.2.4](https://pub.dev/packages/audio_session), MIT, oferece atributos/foco Android, eventos de interrupção e desconexão e configuração para fala/audiobooks. Não são extratores EPUB/PDF nem motores de voz. A compatibilidade efetiva depende também da versão Flutter, WebView, plugins, bibliotecas nativas e seus mínimos Android; não foi resolvida uma árvore de dependências.

**Shell com WebView/JavaScript:** foliate-js ou EPUB.js e PDF.js podem compartilhar parte da leitura entre plataformas. **Inferência:** para o requisito Android de tela apagada, é necessário validar uma ligação com reprodução/serviço nativo ou plugin equivalente; não depender apenas da aba, DOM visível ou timers JavaScript para avançar frases. Renderização e extração web acrescentam ciclo de vida e consumo de memória a medir. Essa avaliação não seleciona Flutter, React Native, Capacitor ou outra stack.

### Projetos abertos que ajudam a investigar a integração

- **Anx Reader:** [README na revisão de 17/10/2026](https://github.com/Anxcye/anx-reader/blob/0c7fc1ad4551f7dbbeba6a6468f69d830957fa2a/README.md) declara Flutter, Android e outros sistemas, EPUB/PDF, TTS e uso de foliate-js; a licença atual é MIT, com histórico de licenças diferentes antes de 1.2.6. O [pubspec](https://github.com/Anxcye/anx-reader/blob/0c7fc1ad4551f7dbbeba6a6468f69d830957fa2a/pubspec.yaml) inclui audio_service/audio_session e fork de flutter_tts. [TtsHandler](https://github.com/Anxcye/anx-reader/blob/0c7fc1ad4551f7dbbeba6a6468f69d830957fa2a/lib/service/tts/tts_handler.dart) e [SystemTts](https://github.com/Anxcye/anx-reader/blob/0c7fc1ad4551f7dbbeba6a6468f69d830957fa2a/lib/service/tts/system_tts.dart) mostram a ligação. É exemplo de código existente, não SDK nem teste aprovado. Há dependência do estado da página para obter texto; sua sobrevivência após descarte da interface requer teste. Não se presumem correção de interrupções, ordem PDF, ausência de rede ou desempenho em 4 GB.
- **Librera Reader:** [README na revisão de 23/10/2026](https://github.com/foobnix/LibreraReader/blob/509ea0b13642e62e08d28107f7b19f394f26cf18/README.md) documenta leitor Android EPUB/PDF, build sobre MuPDF e distribuição GPLv3, além de inventário com MuPDF AGPL e outros componentes. Serve para inspeção futura de integração nativa; a composição de licenças deve ser examinada antes de reaproveitar código. Não foi executado ou auditado nesta pesquisa.

A existência desses aplicativos reduz a incerteza de que alguém integrou componentes semelhantes; não comprova os critérios específicos do VoxLibris, naturalidade pt-BR ou consumo móvel. **Código, ressalva concreta:** no `TtsHandler` do Anx Reader citado acima, o bloco de pausa no início da interrupção está comentado; ao terminar uma interrupção de pausa/duck há chamada a `play()` se o TTS estiver parado, sem verificar nesse bloco se o usuário havia pausado manualmente. Isso não foi reproduzido em aparelho, mas impede usar esse exemplo como prova da política de interrupções desejada.

## 5. Persistência da leitura e da narração

**Documentação.** Navegadores Readium não persistem dados automaticamente. O aplicativo salva `currentLocator`, pode serializar o `Locator` em JSON e restaurá-lo por `initialLocator`. Posições de EPUB não equivalem a páginas visuais após alteração de fonte/tela. [Readium 3.4.0: Navigator](https://readium.org/kotlin-toolkit/3.4.0/guides/navigator/navigator/).

**Inferência de contrato a validar, sem escolha de banco ou esquema:** guardar identidade do arquivo/edição, localizador original e ponto narrado; separar posição visual da posição da fala quando não coincidem. Para EPUB, considerar recurso/CFI ou locator e trecho contextual. Para PDF, página e âncora de texto/geometria. Texto normalizado precisa manter correspondência com o original: índice no texto limpo pode mudar após remoção de cabeçalhos ou atualização do extrator.

O ponto de áudio deve representar o trecho efetivamente falado, não somente o último enviado à fila. Salvar periodicamente e nas pausas reduz perda; depender apenas de `onDestroy` não cobre morte abrupta. Reiniciar a frase pode ser alternativa quando não há posição intra-frase confiável, mas essa tolerância depende de decisão do usuário. A recuperação deve validar arquivo ainda acessível e versão da extração. **Documentação:** `UtteranceProgressListener.onRangeStart`, disponível desde API 26, só é chamado quando o motor fornece informação temporal; não prometer retomada palavra a palavra para qualquer voz. [Android: progresso dos enunciados](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener).

**Documentação/código.** O [guia Media Navigator](https://github.com/readium/kotlin-toolkit/blob/1b1f6b308a7b6f968b2bf1e66c84912879466f75/docs/guides/navigator/media-navigator.md) oferece localização de enunciados e `asMedia3Player`, mas pede serviço próprio. O [adaptador TTS de sessão](https://github.com/readium/kotlin-toolkit/blob/1b1f6b308a7b6f968b2bf1e66c84912879466f75/readium/navigators/media/tts/src/main/java/org/readium/navigator/media/tts/session/TtsSessionAdapter.kt) retorna duração indeterminada e posição temporal zero, com navegação por enunciados. Portanto controles de segundos de um audiobook não podem ser presumidos para TTS direto. O mesmo código trata foco e `becoming noisy`; sua presença não comprova a política de retomada desejada no carro.

## 6. Tela apagada, serviços e interrupções

### Ciclo de vida Android

**Documentação.** `MediaSessionService` permite hospedar player e sessão separados da Activity, publicar controles e receber comandos de dispositivos externos. O serviço pode sair do estado foreground após mais de dez minutos pausado/parado/em erro sem interação. Retomada após término do serviço é opt-in: `MediaButtonReceiver` e `onPlaybackResumption`, usando estado salvo pelo aplicativo. A notificação de retomada do System UI tem condições adicionais, incluindo `MediaLibraryService`; não deve ser prometida por qualquer sessão. [Android: background playback](https://developer.android.com/media/media3/session/background-playback).

**Documentação.** O manifesto deve declarar `FOREGROUND_SERVICE`, o tipo `mediaPlayback` e, conforme target moderno, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. Não há pré-requisito de permissão runtime específico desse tipo. A restrição de seis horas descrita para `mediaProcessing` não deve ser aplicada indistintamente à reprodução. Aplicativos com target Android 15+ não podem iniciar serviço de reprodução por `BOOT_COMPLETED`. Retomar estado após reinício não significa começar a falar automaticamente ao ligar o telefone. [Android: tipos de foreground service](https://developer.android.com/develop/background-work/services/fgs/service-types).

**Documentação.** No Android 13+, notificações de sessões de mídia são uma exceção à mudança de `POST_NOTIFICATIONS`; iniciar FGS não exige essa permissão, mas exige a notificação correspondente. Isso não dispensa permissões e declaração do serviço. [Android: permissão de notificações](https://developer.android.com/develop/ui/compose/notifications/notification-permission).

**Documentação.** Para target Android 12/API 31+, iniciar FGS enquanto o app já está em background é restrito a exceções documentadas, incluindo certas ações do usuário. Planejar início a partir de ação visível e retomada por comandos apropriados, em vez de presumir que um timer possa recriar o serviço a qualquer momento. [Android: restrições ao início de FGS](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start).

**Documentação atual adicional:** Android 17/API 37 introduz restrições a interações de áudio em background, incluindo exigência de Activity visível ou FGS elegível e, para target 37, capacidade while-in-use ligada à intenção do usuário. Algumas falhas podem silenciar áudio sem exceção. Não presumir que um serviço iniciado arbitrariamente em background é suficiente. [Android 17: background audio hardening](https://developer.android.com/about/versions/17/changes/bg-audio). A versão efetivamente instalada no S24 FE não foi informada nem verificada.

### Foco e interrupções

**Documentação.** Usar atributos de mídia/fala, solicitar foco antes de tocar e reagir à perda são responsabilidades da reprodução. O comportamento difere antes/depois de API 26 e 31; fala tem exceções ao ducking/fade automático. Para target 35+, foco exige app no topo ou FGS. Assim, não confiar apenas no silenciamento automático do sistema: a fila de TTS precisa parar de avançar quando o usuário deixa de ouvir. [Android: foco de áudio](https://developer.android.com/media/optimize/audio-focus).

**Inferência/política a decidir e ensaiar:** numa interrupção transitória, registrar se havia intenção de reprodução, pausar e só considerar retomada quando o foco voltar; pausa manual durante a interrupção deve cancelar essa intenção. Perda permanente e ação explícita de parar não devem ser confundidas com interrupção breve. Para fala, pausar durante instruções de navegação pode preservar palavras melhor que reduzir volume, mas isso não foi escolhido pelo usuário.

**Documentação.** O botão Stop de “Active apps” no Android 13+ encerra o aplicativo e o áudio, sem callback de encerramento garantido. [Android: parada pelo usuário](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping). **Inferência:** persistência deve resistir a isso; não se deve prometer reprodução contínua após o usuário encerrar o aplicativo. Remover a Activity dos recentes, matar processo, reiniciar aparelho e parar explicitamente são cenários diferentes a testar.

## 7. Bluetooth convencional do carro

**Documentação.** Android possui A2DP para distribuição de áudio; perfis de telefonia/headset são distintos. [Android: perfis Bluetooth](https://developer.android.com/develop/connectivity/bluetooth/profiles). A narração deve usar saída de mídia, não presumir necessidade de canal de chamada/SCO. Com o telefone pareado pelo sistema, o caso em análise é áudio de mídia pelo carro, sem integração Android Auto.

**Documentação.** A sessão de mídia recebe comandos de periféricos, e desconexão de saída pode emitir `ACTION_AUDIO_BECOMING_NOISY`; o Android recomenda tratar isso para evitar som inesperado no alto-falante. [Android: mudanças na saída de áudio](https://developer.android.com/media/platform/output).

**Inferência de integração:** pausar, salvar o ponto e cancelar a fila ao perder a saída evita continuar “lendo silenciosamente” ou vazar a narração no telefone. Não retomar apenas porque algum dispositivo reconectou; confirmar intenção/comando de reprodução e rota disponível. Comandos play/pause, próximo/anterior, metadados e retomada dependem dos comandos publicados e do carro concreto. Não há evidência de que todos os painéis implementem os mesmos controles ou enviem a mesma sequência de eventos ao desligar a ignição.

**Permissões:** a documentação distingue `BLUETOOTH_SCAN` e `BLUETOOTH_CONNECT` em Android 12+ para uso direto de APIs de descoberta/conexão e interação com dispositivos. [Android: permissões Bluetooth](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions). **Inferência:** reproduzir na rota já gerenciada pelo sistema não justifica, por si só, adicionar varredura, localização ou pareamento ao aplicativo. A necessidade concreta deve ser verificada nas APIs/plugins escolhidos; não foi implementada uma matriz de permissões.

## 8. Voz offline, bateria, memória e arquivos grandes

**Documentação.** A API Android TTS expõe vozes, velocidade, callbacks e limite de entrada por `getMaxSpeechInputLength`; `speak` e `synthesizeToFile` são assíncronos. Não enviar um romance inteiro como uma chamada nem considerar retorno de enfileiramento como reprodução concluída. [TextToSpeech](https://developer.android.com/reference/android/speech/tts/TextToSpeech). `Voice.isNetworkConnectionRequired` indica dependência de rede; o conteúdo da voz precisa estar disponível. [Voice](https://developer.android.com/reference/android/speech/tts/Voice).

Para apps com target Android 11+ que usam TTS do sistema, o guia Readium citado na seção EPUB também documenta a declaração de consulta `android.intent.action.TTS_SERVICE` no manifesto. É visibilidade de pacotes, não permissão para acessar todo o armazenamento ou gravar microfone.

**Inferência:** voz local selecionada e arquivo local devem ser ensaiados com rede desligada, incluindo novo início após matar o processo. As APIs não garantem naturalidade aprovada, disponibilidade de pt-BR em todo aparelho ou licença dos modelos. Motor TTS, modelo e biblioteca leitora têm licenças distintas. Não foi escolhida voz nem avaliado custo de IA online nesta Issue.

TTS direto e síntese antecipada em arquivos são possibilidades diferentes: a primeira exige continuidade do motor e da fila; a segunda permite player de áudio, mas ocupa disco e requer mapeamento áudio-texto. **Inferência:** trocar voz exige regenerar o áudio correspondente; velocidade pode ser aplicada na síntese ou no player, com efeitos a avaliar. Ambas as estratégias podem ser locais; a documentação da API não demonstra qual entrega melhor bateria/latência no conjunto futuro. Pré-gerar o livro todo não é requisito decidido.

**Documentação.** Android limita heap por aplicativo e o limite varia por dispositivo; memória física total não corresponde ao orçamento do processo. [Android: memória do aplicativo](https://developer.android.com/topic/performance/memory/manage-app-memory). **Inferência:** 4 GB de RAM não prova viabilidade; é preciso contar app, runtime, heap nativo, WebView, buffers PDF e motor/modelo de voz, inclusive quando executado em outro processo. Não há números medidos de pico, tempo de abertura, consumo ou taxa de síntese nesta pesquisa.

**Práticas candidatas a teste:** processar texto em trechos limitados, carregar/renderizar páginas sob demanda, limitar cache de imagens e áudio, liberar páginas/documentos/bitmaps, suspender trabalho visual desnecessário com tela apagada e evitar cópias do arquivo inteiro por Base64 entre camadas. A necessidade depende do motor. Uma conta ilustrativa, não medição: bitmap ARGB de 1080 × 2400 × 4 bytes ocupa cerca de 9,9 MiB antes de outros buffers; várias páginas e zoom multiplicam isso. Tamanho em disco e número de páginas não bastam para prever o pico.

**Documentação.** Doze e App Standby afetam CPU/rede; reprodução precisa usar o mecanismo apropriado de mídia. [Android: Doze e App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby). O sistema de áudio gerencia manutenção de vigília durante áudio; existem APIs de wake mode do player. FGS não equivale, isoladamente, a manter CPU acordada em qualquer intervalo entre sínteses. [Android: escolher API para manter dispositivo ativo](https://developer.android.com/develop/background-work/background-tasks/awake). **Inferência:** medir especialmente lacunas entre frases e síntese antecipada; não adicionar wake lock ilimitado como substituto de diagnóstico.

**Documentação OEM.** Samsung documenta apps em suspensão profunda e exceções de suspensão, variáveis por aparelho/software. [Samsung: otimização da bateria](https://www.samsung.com/ie/support/mobile-devices/how-to-optimise-the-battery-life-on-a-galaxy-smartphone/). **Inferência:** ensaiar configurações padrão e economia no S24 FE; se alguma exceção for necessária, registrar o caso e custo. Não presumir que desativar otimização é requisito universal ou solução suficiente.

**Compatibilidade de código nativo:** PDFium/MuPDF e eventuais motores de voz embarcados precisam ter ABI e tamanho de página de memória compatíveis. A documentação Android separa alinhamento ELF, empacotamento e teste em dispositivos de 16 KB. [Android: suporte a páginas de 16 KB](https://developer.android.com/guide/practices/page-sizes). Corrigir apenas ZIP/empacotamento não demonstra compatibilidade dos segmentos ELF. Isso é distinto de RAM total de 4 GB e deve ser verificado no APK efetivo, mesmo que a distribuição inicial seja pessoal.

## 9. Limpeza do texto e arquivos protegidos

**Documentação e inferências delimitadas:** as APIs fornecem texto/estrutura/geometria, mas o relatório não encontrou uma garantia geral de remoção correta de cabeçalhos, notas e hifenização para toda a biblioteca pessoal. Em EPUB, estrutura semântica permite distinguir elementos quando o arquivo os marca corretamente. Em PDF, usar repetição entre páginas, posição e estrutura é heurística; ordenar caracteres geometricamente pode misturar colunas.

Para experimentar, preservar o original e mapear as transformações; detectar cabeçalhos/rodapés repetidos sem remover trechos legítimos; tratar hifens de quebra sem destruir “guarda-chuva”, diálogo e poesia; juntar linhas respeitando parágrafos; revisar abreviações, aspas, ligaturas e notas em pt-BR. MuPDF documenta uma opção de deshifenização, mas seu acerto em português e nos arquivos do usuário não foi medido. O resultado deve ser comparado com trechos de referência, não apenas “soa fluente”: voz fluente pode narrar texto omitido ou fora de ordem.

**Documentação.** PDF pode exigir senha e conter restrições de extração; PDFBox explica esse caso na FAQ citada. `PdfRenderer` antigo não oferece o mesmo caminho de senha da API 35. Readium suporta LCP, mas exige `liblcp` privada fornecida pela EDRLab e fluxo específico de licença/passphrase; não significa abrir qualquer DRM Adobe/Kindle. [Readium: LCP](https://readium.org/kotlin-toolkit/3.4.0/guides/lcp/). **Inferência:** autenticação, eventual acesso inicial à rede e permissões do conteúdo protegido devem ser avaliados separadamente do requisito offline. Não há aprovação para integrar DRM ou contornar proteção.

Arquivo escaneado ou texto sem mapeamento utilizável deve gerar diagnóstico de ausência/limitação do texto narrável. OCR permanece fora de escopo. Extensão `.epub`/`.pdf` não comprova conteúdo válido, descriptografável ou narrável; falhas não podem excluir silenciosamente páginas ou o cadastro do livro.

## 10. O que as evidências permitem concluir e o que falta validar

**Confiança alta:** há componentes abertos e APIs Android documentados para os blocos necessários; Readium EPUB e exibição PDF têm níveis de suporte distintos; posição precisa de persistência do app; serviço de mídia, foco e desconexão exigem integração; API 35 trouxe extração textual ao PdfRenderer; a versão e suas dependências determinam Android mínimo.

**Confiança moderada:** essas peças podem compor um aplicativo que opere independentemente do computador. É inferência de viabilidade técnica baseada nas APIs e nos projetos existentes, não comprovação de um conjunto escolhido.

**Sem evidência suficiente:** qual combinação tem menor consumo, quais tamanhos máximos são aceitáveis, qual voz é natural para o usuário, continuidade real em 4 GB e compatibilidade com o carro. O S24 FE não substitui um aparelho físico de 4 GB; reprodução/audição no computador não comprova CPU, memória, bateria, térmica, WebView ou ciclo de vida móvel.

Experimentos posteriores que responderiam às lacunas, sem terem sido executados ou autorizados como implementação nesta pesquisa:

1. **Corpus com referência:** EPUB refluível/fixo e capítulos grandes; PDF textual simples, duas colunas, notas, cabeçalhos repetidos, fontes problemáticas, arquivo grande e protegido. Comparar sequência e omissões com texto esperado. Incluir arquivo sem texto apenas para verificar diagnóstico, sem OCR.
2. **Importação/posição:** seletor e cópia local sem computador, pouca capacidade de disco, provedor indisponível, arquivo movido, reabertura offline, mudança de fonte/voz/velocidade, página/frase, morte de processo e reinício. Decidir tolerância de repetição/perda antes de declarar aceite.
3. **Sessão de mídia:** bloquear tela, usar outro app, remover Activity, pausar longamente, encerrar pelo sistema/usuário; verificar restauração de estado, notificação e avanço de frases. Não exigir sobrevivência a parada explícita como se fosse funcionamento normal.
4. **Interrupções/carro real:** chamada, áudio concorrente e instrução de navegação; pausa manual durante interrupção; Bluetooth desligado, ignição desligada, afastamento/reconexão e botão play. Verificar ausência de avanço inaudível, de som no alto-falante e de retomada indevida. Android Auto não entra no ensaio obrigatório.
5. **Medições no celular:** registrar modelo, RAM física, Android/One UI, WebView, APK/dependências, voz e arquivo; medir tempo até abrir/primeira fala, síntese frente à duração do áudio, lacunas, pico de memória por processos relevantes, falhas, bateria por período e aquecimento. Repetir na combinação final no S24 FE e em dispositivo físico de 4 GB, com configurações registradas e tela apagada. Fixar limites de aceite com o usuário; nenhum valor foi inventado aqui.

Não foi escolhida arquitetura, motor PDF, stack, versão mínima de produto ou voz. Não houve alteração do mapa, implementação, instalação de dependências, download de modelos, contratação ou PR. Este ramo é artefato de pesquisa descartável e não deve ser integrado.

**Pesquisa concluída; aguardando validação e autorização de encerramento.**
