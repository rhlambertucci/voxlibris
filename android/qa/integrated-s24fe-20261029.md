# #46 — validação integrada no S24 FE, 29/10/2026

## Estado

**Em andamento, sem aceite integrado.** Somente a execução observada nesta
sessão está registrada abaixo. Nenhum critério completo da #46 foi aprovado.
Referências: #46, spec #24 e decisões posteriores da #12. TalkBack real
continua pendente na #47, conforme decisão registrada na #46.

## Linha de base

- Checkout: master limpa, commit `31f1372f57d9424c45cc7868e3861e23c54fb2d4`.
  Registro isolado em `VoxLibris-issue-46`, branch `test/46-validacao-integrada`.
- Aparelho consultado nesta sessão: Samsung Galaxy S24 FE, `SM-S721B`,
  Android 16/API 36, build `BP4A.251205.006.S721BXXSEDZI1`.
- PackageManager: `br.com.voxlibris`, versão 0.1.1, versionCode 2, sem flag
  DEBUGGABLE; instalação inicial 28/10/2026 18:49:52; update 29/10/2026 10:48:52.
  APK/certificado não foram verificados novamente; isso não identifica o commit
  do binário instalado.
- Fonte do sistema 1.0. A flag global accessibility_enabled=1 não identifica
  o serviço ativo nem comprova TalkBack.
- `df -h /data`: 105 GB totais, 82 GB usados, 23 GB disponíveis, arredondados
  pelo comando; não é inventário do aplicativo.
- Bateria inicial 55%, temperatura 34,6 °C; nova amostra 55% e 34,7 °C.
  Alimentação USB e carregamento ativos: não é medição de consumo/autonomia.
- Coleta inicial encerrada em 29/10/2026 13:30:54, UTC−03:00.

## Execução observada

1. `am start -n br.com.voxlibris/.MainActivity` abriu a instalação existente.
2. Toques ADB e hierarquia UI Automator: Início → Acervo → Descobrir → Perfil
   → Início. As quatro abas apresentaram títulos e controles de navegação.
   Isso não comprova renderização, foco, ambos os temas ou acessibilidade.
3. Início informou ausência de leitura para retomar; Acervo mostrou zero livros.
   Perfil mostrou interesses, temas e referências não informados.
4. Descobrir apresentou contexto do pedido e o aviso de armazenamento local.
   Não foram acionados login, pedidos de IA ou busca bibliográfica.
5. PID observado 20044. Memória após navegação: PSS 114755 KB, RSS 182977 KB,
   swap PSS 22172 KB. Amostra pontual, não pico nem consumo de preparo.
6. `logcat -d --pid=20044 -t 300`, filtrado por FATAL EXCEPTION, AndroidRuntime,
   SQLiteException e ANR in, sem correspondências. O recorte limitado não
   demonstra ausência de falhas em toda a sessão.

Até esta coleta inicial: sem reinstalação, limpeza, remoção de recursos, cadastro, edição ou alteração de
permissões/rede/Bluetooth/acessibilidade. Sem testes JVM, lint ou instrumentação
nesta sessão. Nenhum aceite auditivo ou autorização online foi presumido.

## Pendências por critério da #46

1. Navegação integrada: apenas abas observadas; faltam cadastro com/sem arquivo,
   bibliotecas, avaliação, retomada, Papel/Noturno, foco, erros e saídas; TalkBack #47.
2. Leitura silenciosa EPUB/PDF offline: não executada; faltam ausência de voz/modelo,
   navegação, fonte/tema, capítulos/notas, reabertura e alternância mantendo ponto.
3. Sincronização: não executada; faltam áudio real, inline, frases repetidas,
   capítulos e avisos/parada do PDF, com limites explicitados.
4. Preparo integral: não executado; faltam livro representativo, progresso,
   cancelamento/retomada e medidas de tempo, memória e bateria sem limites inventados.
5. Reprodução por 30 minutos: não executada; faltam tela apagada, Bluetooth/carro,
   interrupções, velocidades, distinção entre pausas/cortes, destaque e ponto.
6. Velocidades/latência: não executadas; faltam imediato 0,9×/1,0× e preparado
   1,15×/1,5×/2,0×; metas de primeiro áudio de 1/3/5 s nas condições da spec.
7. Alex/Santa/Dora: falta avaliação humana correspondente a cada voz/runtime.
8. Integração online: não autorizada especificamente nem executada; requer
   autorização prévia de login/dados/consumo e avaliação humana das sugestões.
9. Backup/restauração/atualização: não ensaiados nesta sessão; faltam documentos,
   recursos ausentes, falhas/recuperação e preservação de dados reais.
10. Evidências/aceite: parciais; sem decisão humana de aprovação integrada.

## Próximo bloco

Selecionar com o leitor EPUB e PDF textual de teste e livro representativo para
preparo integral. Acervo observado vazio; não inferir disponibilidade de documentos
ou vozes a partir de sessões antigas. Começar por cadastro e leitura silenciosa.
Não remover recursos existentes nem esgotar disco pessoal para simular falhas.
Sem release, merge ou fechamento de issue/spec/mapa como consequência desta sessão.

## Segundo bloco — documentos fornecidos pelo leitor

Execução entre aproximadamente 13:37 e 13:52, UTC−03:00. O leitor indicou
`C:/Vibe_Coding/VoxLibris/Livros` como fonte dos documentos para o ensaio.

### Corpus e transferência

- EPUB: `dom_casmurro_assis.epub`, 643331 bytes, SHA-256
  `8b62a3766ca35d903e02c5ad67f9ac0f253f70c9ff885459df2c01621642b9ee`.
- PDF: `Dom Casmurro.pdf`, 2051179 bytes, SHA-256
  `639aa4bd21933aa86d31e4b1a62c1472933bb8e8cf2023f1d622eb0a2be12acc`.
- Cópias em `/sdcard/Download/VoxLibris-46/`, com o PDF renomeado para
  `dom_casmurro.pdf`. Hashes consultados no aparelho coincidiram com os originais.
  Nenhum original foi modificado ou excluído. O seletor inicialmente mostrou
  a pasta vazia; após MEDIA_SCANNER_SCAN_FILE, as duas cópias apareceram.

### Cadastro e leitura visual

1. Desligadas as sugestões bibliográficas no formulário antes de digitar.
   O segundo formulário manteve o controle desligado. Nenhuma busca online
   ou integração de IA foi acionada; não foi capturado tráfego de rede.
2. Criados pelo aplicativo dois cadastros sem capa: `Dom Casmurro - QA46 EPUB`
   e `Dom Casmurro - QA46 PDF`, autoria `Machado de Assis`. Cada cadastro foi
   salvo inicialmente sem documento e depois recebeu sua cópia pelo seletor
   Android. O Acervo passou a mostrar dois livros distintos.
3. EPUB: cópia privada reportada de 628 KB; abriu sem acionar reprodução.
   Sumário listou capítulos e permitiu selecionar o capítulo I, Do título.
   Capturas inspecionadas mostraram texto nos temas Noturno e Papel; A+ e
   Próxima foram acionados. Não houve medição quantitativa da fonte nem
   validação de todas as páginas, notas ou conteúdo inline/repetido.
4. PDF: cópia privada reportada de 2003 KB; abriu em fluxo, com 199 páginas.
   Sumário permitiu selecionar o capítulo I na página 12; Próxima página
   levou à página 13. A+ e alternância para Noturno foram acionados.
5. Retomada PDF: sair e usar Retomar leitura retornou à página 13; depois de
   `am force-stop br.com.voxlibris`, nova abertura do app e Retomar leitura
   retornaram à mesma página 13 de 199, com controle Papel indicando Noturno.
   O Acervo continuou mostrando ambos os cadastros após o novo processo.
6. Rede permaneceu na configuração existente: **não comprova modo offline**.
   Recursos de voz existentes não foram removidos: **não comprova leitura
   na ausência de voz/modelo**. Reprodução não foi solicitada durante esse
   bloco visual; não houve captura física de saída sonora para provar silêncio.

### Restrição observada no PDF

O leitor mostrou desde a página 1: Conferir extração, áudio limitado antes
da página 1 e Ordem ou colunas suspeitas; confira o original. A capa extraída
apresentou letras separadas. Na página 12, apareceram cabeçalho/paginação e
hifens de quebra preservados. O aviso continuou na navegação para páginas 12/13.
Isso é evidência de limite explícito deste documento, não aprovação de sua
ordem literária, nem comprovação de detector universal. Não foi acionado
Ouvir PDF; a recusa/parada efetiva da narração ainda precisa de ensaio.

### Tentativa de narração EPUB — Dora, 1,0×

- Selecionado novamente o capítulo I. Toque em Ouvir EPUB solicitado às
  13:50:28,699; coleta às 13:50:31 mostrou Cancelar início e Gerando áudio.
- Log do processo 11893 registrou carregamento da biblioteca Sherpa-ONNX e
  configuração Kokoro local, idioma pt-br, com arquivos em voice-resources.
  A presença efetiva desses recursos distingue este bloco do cenário sem voz.
- Coleta concluída às 13:50:50 mostrou Pausar e Dora · 1,0×. Captura inspecionada
  mostrou faixa de destaque sobre o cabeçalho do capítulo. Uma amostra do
  MediaSession do VoxLibris naquele intervalo estava STOPPED, posição 5415 ms;
  outro player existente no aparelho estava PLAYING. Portanto, UI e essa
  amostra não bastam para afirmar áudio contínuo ou sincronização correta.
- Memória pontual após iniciar: PSS 770349 KB, RSS 895093 KB, swap PSS 316 KB.
  Não é pico de consumo nem medição do preparo integral.
- Pausa solicitada antes da coleta de 13:51:13, que mostrou Parando e Gerando
  áudio. Às 13:51:32 o botão voltou a Ouvir EPUB e apareceu Leitura visual,
  ponto de áudio preservado. Não se mediu a duração física até cessar o som.
- Recorte de 350 entradas do log do processo, filtrado por falha fatal,
  AndroidRuntime, SQLiteException e OutOfMemoryError, sem correspondências.
- **Qualidade auditiva, correspondência do destaque e toque ao primeiro áudio
  não aprovados.** Não existe timestamp da saída sonora; esses horários de
  UI não medem a meta de 5 s com motor descarregado, nem as demais metas.
  Aguardar relato humano do trecho antes de aprovar ou diagnosticar cortes.

### Achados e próximos passos

#### Retorno humano sobre o trecho Dora a 1,0×

O leitor respondeu inicialmente sim à pergunta composta sobre inteligibilidade,
pausas/cortes e destaque. Para evitar interpretar essa resposta como aprovação
de todos os aspectos, foi perguntado especificamente se percebeu pausas ou
cortes indevidos no áudio da Dora. Resposta explícita: **Não**.

Resultado restrito ao trecho ouvido: **o leitor não percebeu pausas ou cortes
indevidos**. Isso não aprova a reprodução contínua por 30 minutos, outras vozes,
velocidades, Bluetooth/carro ou a latência. Inteligibilidade ainda não tem
confirmação separada inequívoca.

Em seguida foi perguntado se o destaque no texto acompanhou corretamente a
sentença narrada. Resposta explícita: **Não**. Resultado: **sincronização visual
reprovada no trecho EPUB com Dora a 1,0×**. A ausência de cortes percebidos não
aprova o destaque. Falha aberta, sem causa atribuída nem correção presumida.
A captura local do bloco mostra destaque no cabeçalho do capítulo I, mas não
registra a fala simultânea; isoladamente não identifica qual sentença deveria
estar destacada. É necessário delimitar o comportamento e reproduzi-lo com
correspondência verificável entre sentença reproduzida e destaque.

Esclarecimento posterior do leitor: o destaque estava **atrasado**, marcando
um trecho anterior ao que a voz narrava. O sintoma não é ausência de pintura
nem apenas um pedido de mudar a cor. A causa e a duração do atraso continuam
não determinadas. A correção precisa detectar a defasagem na transição entre
sentenças, não apenas verificar que o destaque eventualmente aparece.

Baseline automatizada após o relato: executado em android/, com JDK 17 e
ANDROID_HOME apontando para o SDK local:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.NarrationSessionsTest' --console=plain
```

Resultado: BUILD SUCCESSFUL em 1 min 1 s, com compilação Kotlin de produção e
testes. Essa suíte existente passou mesmo com o defeito físico relatado; não
é reprodução automatizada do atraso. Instrumentação não foi executada e nenhum
APK foi instalado. Necessário acordar os pontos públicos de teste antes de
escrever a regressão temporal e confirmar o defeito antes de corrigir.

- Detalhes dos livros ainda dizem que a narração será disponibilizada em outra
  etapa, embora o leitor exponha Ouvir e o motor esteja presente. Texto
  desatualizado observado; não corrigido nem encoberto por aceite nesta sessão.
- Retomada PDF e cadastro têm evidência parcial real, mas nenhum critério
  integrado está completo. Ainda faltam bibliotecas/avaliações, offline/sem voz,
  sincronização, preparo, 30 minutos, Bluetooth/carro, outras vozes, velocidades,
  medições confiáveis, dados/recuperação e aceite explícito.
- Capturas locais de apoio em `C:/Android/issue46-*.png`, não versionadas;
  capturas transitórias não são evidência de estado final. Não publicar imagens
  com notificações pessoais. O aparelho foi deixado no EPUB, sem reprodução
  solicitada em andamento. Sem instalação, exclusão de dados ou login online.

## Correção técnica do atraso de destaque — TDD

O leitor autorizou dois pontos de teste: ordenação no caso de uso público de
narração e correspondência temporal no leitor EPUB real. O aceite auditivo do
produto continua distinto dos testes descritos aqui.

### Vermelho antes da correção

1. Acrescentada regressão em NarrationSessionsTest com armazenamento de posição
   suspenso na fronteira de persistência. O player já reportava áudio audível
   em 600 ms, mas o estado público audible permanecia nulo até salvar o ponto.
   O teste falhou com expected ReadingPoint, but was null. Execução focada:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest --tests 'br.com.voxlibris.reader.NarrationSessionsTest.audible sentence is published without waiting for slow position persistence' --console=plain
   ```

2. O emulador API 36 encerrou antes de aparecer no ADB em duas tentativas,
   com e sem aceleração. Não foi declarada execução de testes nesse emulador.
3. Para não atualizar a instalação pessoal, APKs de QA foram gerados com um
   init script Gradle local fora do repositório. Identidades verificadas pelo
   aapt2 antes de instalar: br.com.voxlibris.qa46 e br.com.voxlibris.qa46.test.
   O teste recusa aparelhos físicos quando o alvo não é esse pacote isolado.
   O applicationId normal do projeto não foi alterado.
4. EpubNarrationTimingTest executou no S24 FE com Room, Readium, Opus e Media3
   reais. Síntese substituída por PCM senoidal; documento com hash exclusivo,
   preparo e armazenamento próprios do pacote QA. Nenhuma voz Kokoro foi
   baixada nem os recursos do aplicativo pessoal foram acessados.
5. Antes da alteração de apresentação, o teste Android falhou: esperava
   Capítulo um, A mesma frase., A mesma frase.; recebeu três destaques nulos
   quando a apresentação liberava o início de cada sentença. A correção
   unitária já estava presente nessa execução, isolando a falta de destaque
   na entrega da apresentação como outra dependência temporal inadequada.

### Mudanças mínimas e verde

- O estado de sentença audível passa a ser publicado antes de esperar a
  gravação da posição. O ponto confirmado só muda depois de persistido.
- A apresentação EPUB agora aplica o destaque da sentença, além de verificar
  sua visibilidade, antes de liberar o player. O acompanhamento de áudio e
  as reapresentações existentes continuam ativos.
- A regressão unitária passou. Ela também verifica que o estado de ponto
  confirmado não antecipa a conclusão da gravação.
- A regressão Android original passou em 33,670 s. Foi ampliada para observar
  também o destaque na notificação de sentença audível e executada em Papel e
  Noturno: **2 testes aprovados**, 63,918 s, no pacote QA do S24 FE.
- Os testes comparam as três primeiras ocorrências em ordem, incluindo frases
  repetidas. Não demonstram todas as transições de Dom Casmurro, capítulos,
  inline, mudanças de velocidade, latência física ou fidelidade auditiva.

### Verificação integral

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

Comando sem o init script de QA, concluído em 56 s: **140 testes JVM, zero
falhas/erros/ignorados; lint com zero erros e 23 avisos**. Os APKs normais foram
reconstruídos, mas não instalados no aparelho. A instrumentação executada
limita-se aos dois testes de sincronização, não à suíte Android completa.

PackageManager confirmou depois dos testes que br.com.voxlibris continua na
versão 0.1.1/versionCode 2, com instalação inicial e última atualização
inalteradas. A correção **ainda não está instalada nesse aplicativo**.

### Revisão do fixture e verificação visual independente

A revisão Standards apontou dois problemas no teste inicial: consultar o nome
privado do registro CSS não comprova pintura visível, e a proteção do fixture
começava depois de mutações e podia interromper a limpeza na primeira falha.

- O teste agora deriva retângulos dos seletores e offsets públicos das três
  ocorrências, usando APIs DOM padrão. Após uma barreira de quadro da WebView,
  captura a tela e verifica a pintura âmbar nesses retângulos. Exige somente a
  ocorrência esperada destacada, tanto na entrega da apresentação quanto na
  observação do estado público audível. Não consulta registros CSS, nomes de
  elementos de destaque nem variáveis privadas de renderização.
- Recursos e restaurações são registrados dentro da proteção, desde a abertura
  do banco e antes da importação. Todas as liberações são tentadas mesmo se o
  flush ou outra etapa falhar; erros de limpeza são preservados como suprimidos.
  Falhas do observador são encaminhadas ao teste, permitindo seu encerramento
  protegido em vez de uma exceção não tratada no lifecycleScope.
- O oracle por pixels reprovou os dois temas em 64,558 s, mesmo com o primeiro
  ajuste temporal. As capturas locais mostraram a faixa acima do texto: os
  retângulos da sentença estavam em coordenadas de viewport, mas os filhos da
  camada visual usavam sua própria origem. O registro CSS correto mascarava
  esse deslocamento na versão inicial do teste.
- A camada agora desconta sua origem real ao posicionar cada faixa. Essa
  alteração isolada corrigiu a terceira ocorrência, mas a segunda continuou
  sem destaque: a atualização assíncrona de estado não audível podia limpar a
  apresentação da próxima sentença enquanto ela era preparada. A atualização
  agora ignora esse intervalo, observa o estado atual e reage também à mudança
  de preparação, inclusive para limpar após seu cancelamento.
- Com ambas as correções, o teste Papel passou em 35,457 s. Removidas as sondas
  temporárias, a versão final passou em Papel e Noturno: **OK (2 tests)**,
  **66,602 s**, no pacote isolado do S24 FE. O oracle visual tornou-se vermelho
  com a implementação anterior e verde com a correção; o verde anterior baseado
  apenas no registro CSS não é considerado evidência de pintura correta.

Execução final da instrumentação, após build dos APKs QA e verificação de suas
identidades com aapt2:

```powershell
adb -s RQCY4048S2F shell am instrument -w -r -e class br.com.voxlibris.EpubNarrationTimingTest br.com.voxlibris.qa46.test/androidx.test.runner.AndroidJUnitRunner
```

Repetido o comando de verificação integral sem init script: **BUILD SUCCESSFUL
em 30 s; 140 testes JVM, zero falhas/erros/ignorados; lint com zero erros e 23
avisos**. APKs normais reconstruídos, não instalados. O teste JVM focado em
NarrationSessionsTest também passou: dez casos, zero falhas/erros/ignorados.

As capturas diagnósticas locais não são publicadas por conterem a barra de notificações do aparelho.
O teste aguarda quadros e altera a duração da entrega de apresentação; não mede
latência de início, precisão audiovisual em milissegundos nem sincronização
auditiva com uma voz real. A observação do estado audível de Media3 não
substitui ouvir e confirmar Dora com Dom Casmurro no aplicativo corrigido.

### Revisão Spec: interrupção entre apresentação e player

A revisão Spec não encontrou desvio de escopo. Registrou o aceite físico ainda
parcial e a falta de cobertura de cancelamento/falha depois da apresentação.
Apontou também um risco P2: pintar enquanto audible ainda é nulo pode deixar
destaque órfão se o efeito não reagir ao encerramento da preparação.

- Duas regressões de NarrationSessionsTest suspendem exatamente a gravação
  posterior ao callback público de apresentação. Uma pausa enquanto a gravação
  está suspensa; a outra libera a espera e faz a gravação falhar. Ambas verificam
  que o player nunca iniciou, o estado encerrou a preparação e o ponto anterior
  continua recuperável. Os doze casos da classe passaram.
- Duas regressões adicionais do leitor real interrompem o callback de
  apresentação depois de verificar sua pintura: pausa no tema Papel e falha
  deliberada na fronteira de apresentação no Noturno. Após encerrar o estado
  ativo/preparação/parada, exigem ausência de pintura nos retângulos das
  ocorrências e nenhuma emissão audível. Não simulam falha de Room no Android;
  essa fronteira de persistência é exercitada no teste JVM descrito acima.
- Para comprovar o risco, removida temporariamente somente a chave preparing
  do efeito de destaque. A regressão de pausa falhou em **31,030 s**: esperava
  nenhum retângulo pintado depois da parada e encontrou o primeiro capítulo
  ainda destacado. A chave foi restaurada; nenhuma reversão temporária ficou
  no código de produção.
- A primeira execução ampliada teve três aprovações e uma falha de captura na
  primeira apresentação Noturna, antes de disparar a falha deliberada. O oracle
  ainda lia a geometria antes de aguardar o quadro. A leitura foi movida para
  depois da barreira visual, aproximando geometria e captura do mesmo quadro,
  sem polling pelo destaque nem relaxar o critério de pintura. O caso isolado
  passou em **32,038 s**. Isso não demonstra por si só ausência de flakiness.
- A repetição dos quatro casos ainda teve três falhas, portanto mover somente
  a leitura da geometria não foi tratado como solução. Sondas temporárias de
  estado e imagem foram usadas para distinguir a camada DOM da imagem capturada.
  Foram removidas do teste final, que continua independente dos nomes privados.
- O oracle final aguarda a confirmação de quadro após o callback visual da
  WebView (API 29+, como neste aparelho API 36), lê a geometria pública e usa
  PixelCopy da janela, em coordenadas de janela. Em APIs anteriores mantém a
  barreira por quadros de animação; esse fallback não foi validado no aparelho.
  Não há polling pela cor esperada, repetição da asserção até passar ou espera
  temporal arbitrária. O bitmap é liberado também se a coleta for cancelada.
- A primeira execução com confirmação de quadro/PixelCopy aprovou os quatro
  casos em **134,498 s**. Isso inclui pintura ordenada nos dois temas, pausa
  antes do player e falha da apresentação antes do player.
- A versão final, incluindo liberação do bitmap em cancelamentos, repetiu os
  quatro casos: **OK (4 tests), 135,738 s**. São duas execuções consecutivas
  aprovadas com esse oracle, não uma garantia de ausência futura de flakiness.

### Resultado final das revisões e validação técnica

- **Standards:** dois achados P2 tratados: acoplamento ao registro privado de
  destaque e proteção incompleta do fixture. O teste final observa pintura e
  todas as etapas de limpeza são tentadas independentemente.
- **Spec:** um risco P2 tratado e a lacuna de regressão coberta: o encerramento
  da preparação dispara a limpeza, validada em pausa e falha antes do player.
  As duas novas regressões JVM exercitam o checkpoint posterior à apresentação.
  O outro requisito parcial, aceite humano integrado da #46, continua pendente.
  Nenhum desvio de escopo foi apontado; a revisão externa foi estática sobre o
  WIP inicial, e os ajustes e revalidações posteriores foram feitos localmente.
- Último build normal, sem init script QA: **BUILD SUCCESSFUL em 25 s**, com
  **142 testes JVM, zero falhas/erros/ignorados; lint com zero erros e 23 avisos**.
  A classe NarrationSessionsTest contém doze casos aprovados. A instrumentação
  física limita-se aos quatro casos descritos, não à suíte Android completa.
- APKs normais reconstruídos, não instalados. O PackageManager continua
  informando br.com.voxlibris 0.1.1/versionCode 2, instalação inicial em
  2026-10-28 18:49:52 e última atualização em 2026-10-29 10:48:52. A atualização
  assinada para repetir Dora com o documento real ainda precisa ser preparada;
  não houve alteração dessa instalação nem fechamento da issue.

### Reprodução no pacote físico isolado

O init script local de QA não faz parte do aplicativo e não altera seu ID
normal. Seu conteúdo para reproduzir a execução física é:

```groovy
gradle.beforeProject { project ->
    project.pluginManager.withPlugin('com.android.application') {
        project.extensions.getByName('androidComponents').finalizeDsl { android ->
            android.defaultConfig.applicationId = 'br.com.voxlibris.qa46'
            android.defaultConfig.testApplicationId = 'br.com.voxlibris.qa46.test'
        }
    }
}
```

Usado com `-I C:/Android/issue46-qa.init.gradle` no build de assembleDebug e
assembleDebugAndroidTest. Antes de cada instalação foram conferidos os IDs
nos APKs com aapt2; somente esses dois pacotes QA foram instalados com `-r`.
Não usar APK com ID normal nessa etapa nem remover a instalação pessoal.

### Pendência de aceite físico

Revisar o diff e repetir o trecho com Dora no APK corrigido, usando os recursos
reais e os documentos do leitor, antes de aprovar a sincronização física.
O sucesso dos tons sintéticos não transfere aceite para Kokoro ou outra voz.
Os demais critérios integrados continuam pendentes; sem release, merge ou
fechamento automático de issue/spec/mapa.
