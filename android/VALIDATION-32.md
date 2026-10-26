# Conversas e interpretações do perfil — issue #32

Implementação de [#32](https://github.com/rhlambertucci/voxlibris/issues/32), subordinada à [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24) e às decisões posteriores de [#12](https://github.com/rhlambertucci/voxlibris/issues/12). Base `0e618e886e7b4c1040dffdcce30d15718209a704`; branch `feat/32-interpretacoes-ia`.

## Comportamento

Perfil → Conversas e interpretações da IA abre os casos de uso públicos `ProfileConversations`. Conversas são opcionais, locais, individuais e persistentes. Criar, pular a pergunta, pausar, retomar e apagar não chama o provedor. Exclusão exige confirmação e preserva avaliações, análises e preferências já incorporadas ou recusadas. Pular marca somente a pergunta local, sem inventar mensagem enviada. Não há questionário obrigatório.

Escrever pedido e Solicitar nova análise abrem rascunhos. O resumo inicial vem somente das preferências efetivas, é editável/apagável e nunca é autorização. Não são consultados livros, notas, contextos ou mensagens para enriquecer o pedido. Uma prévia mostra a finalidade, o pedido corrente, o resumo exato, o destino/modelo, custo e incertezas de privacidade. Somente a confirmação marcada habilita o envio. Editar invalida a prévia; falhar, cancelar a coroutine ou enviar consome sua autorização. Não há credencial em estado de interface, consulta a cada edição, repetição automática, renovação automática nem fallback de modelo/cobrança.

`GenerationInput` limita a fronteira externa a finalidade, pedido atual e resumo autorizado. O adaptador acrescenta instruções fixas públicas, sem dados pessoais adicionais. Histórico local, `previous_response_id`, conversa remota, EPUB/PDF, trechos, avaliações e ferramentas não são anexados. A interface avisa o leitor para não inserir esse material manualmente nos campos livres; o aplicativo não classifica semanticamente texto digitado.

Cada resposta é dado não confiável: mensagem literal e até vinte interpretações tipadas, nunca comandos. As propostas ficam separadas das declarações, sem efeito no perfil efetivo até a revisão explícita. Aceitar/corrigir preserva origem e redação original; recusar grava estado persistente. `ReaderProfile.effective()` conserva a prevalência integral da declaração em cada campo. Recusas são comparadas pelo texto original/corrigido normalizado, independentemente do campo escolhido pelo modelo (caixa, acentos, pontuação e espaços); não se presume equivalência semântica entre paráfrases. Itens já aceitos não voltam a pendentes. Nova análise é sempre explícita, preserva a anterior e apresenta propostas novas/ausentes, além dos dois textos de análise. Diferenças não revogam preferências aceitas automaticamente.

`Profiles.restart` continua removendo somente declarações e inferências não recusadas; não chama IA e preserva acervo, avaliações, contextos, conversas e registros de análise. Revisão de uma inferência removida é rejeitada, sem recriá-la.

## Autorização, concorrência e custos

`GenerationPolicy` serializa pedidos e rejeita concorrência por `tryLock`, sem enfileirar um segundo consumo. O aplicativo fornece a mesma instância às gerações; grupos futuros de recomendações devem receber essa política, em vez de criar um gate independente. `ConversationStore` conserva o limite em US$ por pedido, reutilizável por esses grupos. Não existe teto mensal presumido.

Uma estimativa confiável acima do limite exige confirmação adicional. Zero e ausência de limite são distintos. Representações monetárias possuem tamanho/escala limitados para impedir expansão numérica descontrolada. Mudança do limite ou pausa/exclusão da conversa invalida uma prévia antes de consumir. Na rota SIWC adotada, não foi estabelecida estimativa confiável de consumo por conta: `SiwcProfileProvider.estimate` retorna ausência, e a autorização explica essa incerteza e o possível uso do plano/créditos para apps. Os testes exercitam também estimativas controladas, incluindo confirmação acima do limite.

## Persistência e transporte

Room v7, com migração automática v6→v7 compatível: acrescenta `profile_conversations`, `profile_analyses`, `generation_settings` e `profile_inferences.originalText` com padrão vazio. Inferências antigas recuperam a própria redação como original. Resposta, propostas e análise/conversa são gravadas na mesma transação; falha de escrita restaura o estado anterior. Conversas não possuem cascata para preferências ou avaliações. Ordem local de análises é persistida.

O adaptador substituível lê o cofre SIWC existente somente no envio, verifica validade e scopes e usa exclusivamente `POST https://api.openai.com/v1/responses`, modelo `gpt-6-luna`, `store:false` e `stream:true`. Aguarda `response.completed` com estado completed e rejeita stream interrompido, incomplete, falha tardia, campos/tipos inválidos e interpretação sem campo conhecido. Não aceita ações/ferramentas vindas do modelo. Transporte sem redirecionamento, com limites de tamanho, tempo de conexão/leitura e duração de leitura. Não guarda resposta parcial como sucesso nem registra corpo/tokens em logs. Nenhuma dependência, permissão Android ou backend novo.

Fontes oficiais conferidas em 26/10/2026: [modelos e inferência SIWC](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference), [erros e recuperação](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery). Condições de autenticação e privacidade existentes em [SIWC.md](SIWC.md) e [#21](https://github.com/rhlambertucci/voxlibris/issues/21). `store:false`, apagar conversa e revogar sessão não comprovam retenção zero, ausência de treinamento ou exclusão remota.

## Verificações

Testes determinísticos sem credenciais ou inferência real:

- `ProfileConversationsTest`: casos de uso públicos, com armazenamento/provedor controlados; autorização exata e descartável, ausência de histórico automático, custo, concorrência compartilhada, falha sem repetição, pausa, pulo, exclusão, revisão, prevalência declarada e recusa persistente.
- `ConversationsPersistenceTest`: Room em disco, reabertura, migração desde esquema v6, correção/origem/recusa/custo e rollback real após proposta, com falha SQL na gravação da análise. Confere preservação de livro/avaliação e recomeço sem reanálise.
- `SiwcProfileGenerationTest`: JSON Android e parser real, com HTTP e credenciais fictícios; corpo enviado, modelo/flags, conclusão do stream, falhas tardias/incompletas/malformadas, acesso inválido e limite de uso sem fallback.
- `ConversationsUiTest`: Compose e Room reais com provedor controlado; autorização desmarcada após restauração de composição, dois temas com fonte 130%, conteúdo exato enviado, correção/recusa, custo, pulo, pausa/retomada, falha com resposta anterior preservada e exclusão individual.

Comandos em `android/`:

```powershell
$env:ANDROID_HOME = 'C:\Users\rhlam\AppData\Local\Android\Sdk'
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests br.com.voxlibris.profile.ProfileConversationsTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

A suíte Android pode rodar por `connectedDebugAndroidTest`. Para conservar capturas `files/qa`, instalar os dois APKs com `adb install -r` e executar `adb shell am instrument -w br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner`, conforme o README. O Gradle pode remover os arquivos do aplicativo ao finalizar a instrumentação. Reabertura Room e restauração de composição não comprovam reinício de processo ou aceite físico.

Checks após as correções da revisão em 26/10/2026: 52 testes unitários passaram; `lintDebug` sem erros, com 11 avisos; APK de desenvolvimento e APK instrumentado compilados. O teste que reapresentava recusa em outro campo falhou antes da correção e passou depois. Varredura dos novos arquivos de produção sem logs de conteúdo/credenciais nem marcadores de chave privada/token real. Consulta [OSV querybatch](https://google.github.io/osv.dev/post-v1-querybatch/) das 105 coordenadas Maven únicas resolvidas em `debugRuntimeClasspath`: nenhuma vulnerabilidade conhecida retornada; a cobertura do catálogo não garante ausência de vulnerabilidades. Nenhuma dependência foi adicionada ou atualizada.

Suíte Android completa final: **49/49 passaram** no emulador API 36, em 167,955 segundos, por instrumentação direta. Na primeira execução completa, dois percursos preexistentes de `ProfilesUiTest` falharam (mensagem de erro não localizada e timeout ao fechar contexto); ambos passaram isoladamente e na execução completa final. Não foi alterada a implementação de salvamento de perfil/contexto nem esses testes para mascarar as falhas. Essa variação deve permanecer visível como limite de estabilidade do ensaio. Uma tentativa intermediária de iniciar a instrumentação não anexou o processo, sem executar testes; encerrar os processos de teste e reiniciar a instrumentação resolveu o impedimento.

Evidências locais geradas em `build/validation32-dependencies.txt`, `build/osv32.json` e `build/qa32/interpretacoes-*.png`; arquivos gerados não são versionados. As quatro capturas de prévia/revisão nos temas Papel/Noturno, fonte 130%, foram inspecionadas sem cortes de texto ou controles inacessíveis.

O log da suíte Android final está em `build/instrumentation32-final.txt`. Não houve inferência, credencial pessoal ou consumo real em nenhuma execução.

## Aceite físico no S24 FE Android 16 — pendente

Atualizar com a assinatura existente, sem desinstalar. Sem rede/conta: abrir Perfil, pular conversa, criar/pausar/retomar/apagar conversas e configurar limite; conferir avaliações e acervo preservados. Em ambos os temas com fonte ampliada e teclado, editar pedido/resumo, cancelar ou voltar descartando rascunho e conferir que nenhuma transmissão ocorre. Reiniciar o app entre alterações confirmadas e conferir os dados.

Somente em ensaio explicitamente autorizado de inferência, dados pessoais e consumo: conectar SIWC, revisar o resumo mínimo e o pedido, conferir aviso de custo desconhecido e autorizar um pedido. Corrigir/aceitar/recusar interpretações, pedir outra análise e conferir diferenças/recusas; verificar declaração prevalente, indisponibilidade/falha sem repetição e recomeço sem apagar acervo nem gerar análise. Não extrair credenciais. Testes automatizados e emulador não substituem esse ensaio.

## Revisão

Revisão interna pela skill `code-review`, com dois agentes em paralelo sobre `0e618e8...2beb81b`. A correção dos achados foi realizada e verificada pelo implementador, sem nova revisão externa. Esta execução não substitui a auditoria em nova thread independente exigida antes de PR. Nenhum PR, merge, envio remoto, inferência real ou gasto está incluído nesta entrega.

## Standards

Zero violações documentadas; um julgamento opcional, sem bloqueantes ou recomendados. Duplicated Code: `ConversationViewModel.saveCost` repetia a política de precisão/escala de `ProfileConversations.configureCostLimit`. O revisor observou risco de divergência futura, sem defeito funcional demonstrado, e sugeriu compartilhar o predicado conservando parsing/mensagem na interface.

Destinação: resolvido nesta implementação. `validGenerationCost` é o predicado único, usado pela configuração, pela estimativa e pela interface. Parsing e apresentação continuam na interface; os testes permanecem pelos casos de uso públicos.

## Spec

Um achado recomendado, sem outros desvios demonstráveis: a #32 exige “recusa persiste, impedindo reapresentação automática”, mas a comparação incluía o campo. Após recusar THEMES/“Ficção científica”, uma nova resposta INTERESTS/“Ficção científica” criaria proposta pendente idêntica. O revisor recomendou tornar a identidade da recusa independente da classificação do modelo e cobrir o caso determinístico.

Destinação: corrigido. Recusa compara texto original/corrigido normalizado, sem depender do campo. Aceitos continuam deduplicados por campo e texto. A regressão de caso de uso foi reproduzida falhando antes da correção e passou depois; a verificação Room também exercita mudança de campo após uma recusa. Não se presume identificação semântica de paráfrases.

Resultado dos eixos: Standards, um opcional resolvido; Spec, um recomendado corrigido. Nenhum bloqueante identificado. A auditoria independente futura deve conferir o diff final, incluindo essas correções.
