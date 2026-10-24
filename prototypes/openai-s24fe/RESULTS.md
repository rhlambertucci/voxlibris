# Evidências parciais — acesso OpenAI no S24 FE

Data: 24/10/2026. Ticket: [Validar acesso OpenAI pelo VoxLibris no S24 FE](https://github.com/rhlambertucci/voxlibris/issues/20). **Aberto; sem parecer humano conclusivo.**

## Pergunta e limites

Acesso autorizado pelo próprio VoxLibris à API pública com uso do plano, sem servidor próprio nem cobrança adicional. O material atual prepara o ensaio e verifica dublês no emulador e no aparelho. **Ainda não responde à pergunta de viabilidade real.** Não houve registro, login, consulta autenticada de catálogo, inferência, consumo deliberado de franquia ou gasto.

## Documentação reconsultada

Fontes primárias consultadas em 24/10/2026; não comprovam elegibilidade da conta/APK. A pesquisa anterior e seu protocolo permanecem a referência de origem: [reaproveitamento OpenCode no Android](https://github.com/rhlambertucci/voxlibris/blob/e7a3e756ea23e889f80dcdc3b4baabf98a958167/docs/research/integracao-opencode-android.md).

- [Registro e sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in): registro próprio, identidade e concessão devem ser verificados; callback loopback prescrito. O APK atual apenas simula esses passos.
- [Modelos e inferência](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference): catálogo da conta e Responses pública; resposta parcial não equivale a conclusão. Nenhum catálogo real consultado.
- [Limites da preview](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations): campos e recursos aceitos precisam ser respeitados na futura etapa real. A demo não testa compatibilidade do serviço.
- [Contas e sessões](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions): renovação e revogação são operações distintas do sign-in e da exclusão local. Nenhuma delas exercitada com credenciais reais.
- [Uso do plano](https://learn.chatgpt.com/docs/sign-in-with-chatgpt): uso compartilhado com limites do plano; nenhum consumo ou custo específico medido aqui.
- [Keystore Android](https://developer.android.com/privacy-and-security/keystore) e [backup](https://developer.android.com/identity/data/autobackup): referências para o armazenamento experimental. Usar Keystore não prova proteção por hardware ou impossibilidade de extração de bearer pelo processo autorizado.

Política de retenção/treinamento aplicável à futura conexão pessoal não foi estabelecida por estas páginas. Continua pendente; não há autorização para dados reais. Não transferir conclusões de API key de plataforma para esta rota.

## Conferências locais realizadas

- SDK 36, build-tools 36.0.0, JDK Microsoft OpenJDK 17.0.19. Build nativo sem Gradle ou bibliotecas adicionais; código de bancada em Java, sem alterar a escolha Kotlin/Compose de produção.
- APK compilado e assinatura v2/v3 verificada. minSdk 26, target/compile SDK 36. O minSdk de bancada não amplia a garantia de suporte do produto.
- Hash SHA-256 do APK com correção de preconexão: `74271E26DB488F9D0AEA708E6A7EF2A42285921CA7874DBDB471C431642C4120`.
- HTML inspecionado em 728 px e 390 px; sem mensagens de console na renderização. Detector mecânico sem achados. Cinco percursos executados no modelo puro: retorno repetido não aumenta trocas, recusa/invalidez não permite pedido, morte perde tentativa, código expirado conserva registro e falhas preservam a lista anterior. São demonstrações do modelo, sem teste de rede.

## Emulador Android 16 — observações reais, credenciais fictícias

Alvo: AVD `medium_phone`, `sdk_gphone64_x86_64`, Android 16. Não é Samsung nem ARM64; sem equivalência presumida ao S24 FE. Somente o aplicativo de bancada e o navegador local foram operados. A configuração inicial do Chrome foi concluída sem login de navegador.

- Instalação e abertura: sucesso.
- Navegador externo carregou a página pelo loopback do emulador; callback aceito, contador passou de 0 a 1 e listener fechou.
- Primeiro ensaio revelou encerramento indevido em conexão de navegador abandonada/sem pedido. A conexão individual agora pode expirar sem cancelar o listener; nova execução aceitou o callback. A correção não foi auditada como servidor HTTP geral.
- Recriação da Activity conservou o estado do processo.
- Dado fictício: cifra AES-GCM com chave AndroidKeyStore, escrita AtomicFile em noBackupFilesDir e releitura conferida no próprio app.
- Reautorização com client ID fictício divergente: rejeitada, mantendo contador de trocas e registro anterior.
- Recusa: encerrou tentativa sem incrementar trocas.
- State incorreto: rejeitado sem incrementar trocas.
- Código expirado simulado: registro conservado; não instalou credencial nova. Não houve chamada a token endpoint.

Morte de processo seguida de abertura descartou a tentativa antiga e reiniciou os contadores. Timeout real, rotação física, reabertura de dado cifrado em processo novo, restauração/transferência e todos os erros de rede reais precisam de evidência separada. Guardar um marcador não prova guarda completa de tokens.

## S24 FE físico — etapa de dublês

ADB confirmou modelo SM-S721B e Android 16. A versão 0.1 com hash acima foi instalada. Não se publica serial/identificador do aparelho.

- Navegador externo carregou a página local. Callback com concessão fictícia aceito: uma troca, conexão fictícia disponível e listener encerrado.
- Cifra AES-GCM/AndroidKeyStore, escrita atômica e releitura do marcador fictício: resultado positivo no próprio app.
- Recusa e state incorreto: nenhuma troca adicional e tentativa encerrada.
- Código expirado fictício: registro preservado e falha explícita; nenhuma credencial nova.
- Tentativa pendente permaneceu após recriar a Activity. Isso não substitui ensaio de rotação física.
- Force-stop seguido de abertura: tentativa antiga não restaurada, listener fechado e contadores zerados.

Parecer humano registrado nesta conversa: **“Sim, aceitáveis para o experimento”**, em resposta à avaliação da clareza do estado e do retorno manual do navegador. Esse parecer aprova somente a etapa simulada; não autoriza registro ou login real, não escolhe provedor/modelo e não aprova encerramento.

## Versão 0.2 — preparação real ainda sem execução autenticada

APK compilado e assinado: `214542F645C4081C12CDFD993DEEA2E4CD2A0AB8D4E557800ED9767552B0C8E9`. A versão 0.1 permanece no S24 FE; não foi substituída silenciosamente por código com login.

Tela separada com consentimento explícito para login; abrir a tela não conecta. Catálogo por ação manual, modelo explicitamente selecionado e confirmação mostrando o texto sintético. Um marcador protegido impede segundo pedido na mesma instalação, inclusive após falha ou reinício. Sem fallback pago ou retries de aplicação.

No emulador, o mesmo verificador OIDC preparado para uso real aceitou um token fictício RS256 e rejeitou **6/6** alterações: issuer, audience, subject, nonce, expiração e assinatura. Não acessou rede. Fonte do ensaio local: botão “Conferir OIDC com dublês (sem rede)” da tela real.

Discovery público consultado sem autenticação: `https://auth.openai.com/.well-known/openid-configuration`, issuer auth.openai.com, RS256, endpoints oficiais de autorização/token/revogação/JWKS. Não foi uma concessão ou registro.

Código de protocolo escrito para a bancada, sem copiar o plugin OpenCode/DevKit nem incorporar bibliotecas. A execução real não foi iniciada. Guardas de segurança e primitivas não são auditoria integral; validade dos tokens concedidos, admissão do cliente, refresh/revogação reais, exclusões de backup/transferência e interpretação de consumo permanecem por comprovar.

## Continuidade

Próximo portão: autorização específica para instalar a versão preparada, registrar/login real como VoxLibris, com login conduzido pelo leitor, e consultar o catálogo. Escolher modelo antes do único pedido sintético. Sem escolha de provedor/modelo por presunção, sem servidor próprio, sem caminhos de outro cliente, sem créditos pagos. Não fechar a issue; não lançar decisão conclusiva no mapa.

## Execução autorizada e diagnóstico do ciclo de vida

Após a entrega parcial inicial, o leitor respondeu **“Sim”** à autorização específica para instalar o APK preparado, registrar como VoxLibris, conduzir o login no S24 FE e consultar o catálogo **sem inferência**. Essa autorização não inclui enviar o pedido sintético.

O leitor concluiu duas rodadas no navegador e informou o retorno. O callback foi aceito pelo APK, que conservou o client ID emitido antes da troca. Entretanto, a troca do código falhou com UnknownHostException; na segunda rodada, a instrumentação sanitizada localizou a falha no token endpoint auth.openai.com. Nenhuma credencial de acesso foi instalada nessas duas rodadas. A concessão pelo navegador, sozinha, não foi tratada como login integral comprovado.

### Reprodução sem credenciais e diagnóstico

1. DNS do sistema resolveu auth.openai.com e api.openai.com; permissão INTERNET do APK concedida. Restrição global de dados em segundo plano reportada como desativada. Nenhuma configuração foi alterada.
2. No próprio APK, discovery público respondeu e catálogo sem bearer devolveu 401, esperado para esta consulta sem autorização.
3. POST ao token endpoint com somente `grant_type=voxlibris_invalid_diagnostic`, sem client ID/código/token, respondeu com 400/401 em primeiro plano e numa saída curta ao fundo.
4. A mesma chamada pública após **20 s** no fundo reproduziu a falha de DNS. Estado do próprio APK: LAST_ACTIVITY; netpolicy mostrou `blocked=APP_BACKGROUND, allowed=NONE, effective=APP_BACKGROUND`. Serial, UID, identificadores de concessão e tokens não são publicados.

Conclusão sustentada pela reprodução e pelo estado do sistema: a troca estava tentando usar rede quando o APK já se encontrava efetivamente bloqueado em segundo plano. Isso não demonstra uma regra universal de todos os Android nem revela qual configuração OEM originou a política. [Referência de ciclo de vida Android](https://developer.android.com/guide/components/activities/process-lifecycle), reconsultada em 24/10/2026, orienta evitar trabalho de processos em cache; o bloqueio observado acima é evidência do aparelho.

### Correção e conferência sem credenciais

Versão **0.3-foreground-exchange**, APK SHA-256 `2AB920322F36990A34361B74B69DF4C88F0A08BA2D8DB3393F1B6D5B3E0E9B14`, compilada, assinada e instalada no S24 FE. O callback agora valida o retorno e conserva o registro emitido, mas mantém a troca pendente somente em memória. Não faz rede de troca no listener. O leitor volta ao APK e a ação **Concluir conexão após voltar ao app** executa a troca em primeiro plano. Não houve adição de serviço, backend, biblioteca ou alteração de configuração do telefone.

Conferência no mesmo aparelho: diagnóstico público colocado na mesma fila após 20 s no fundo; ao retornar, estado **“retorno recebido; concluir no app”**, sem chamada de troca no fundo. Ao concluir em primeiro plano, o POST público obteve a resposta 400/401 esperada. Isso valida a fila e a retomada, não uma concessão real.

Nova autorização no navegador foi aberta com a correção, dentro da autorização humana já concedida. No momento deste registro, aguarda retorno do leitor e conclusão no APK. Catálogo autenticado, credencial validada, renovação/revogação real e inferência continuam pendentes. Não registrar este diagnóstico como decisão conclusiva de viabilidade nem fechar a issue.
