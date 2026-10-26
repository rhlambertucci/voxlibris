# Acesso SIWC — Issue #31

Implementação no aplicativo de produção da [Issue #31](https://github.com/rhlambertucci/voxlibris/issues/31), subordinada à [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24). Base aprovada: `caa9ea169320d038c439c4f1cee3159691a7dbfb`. Branch: `feat/31-acesso-siwc`.

## Comportamento

Em Perfil, a seção Conexão para IA permite conectar, renovar, revogar e apagar credenciais locais. Nenhuma dessas operações solicita inferência, consulta catálogo autenticado ou verifica saldo. O estado apresentado vem do cofre e da validade local; não demonstra disponibilidade atual do serviço. Acervo, avaliações, leituras, contextos e perfil não dependem da sessão. GPT-6-Luna permanece a configuração inicial aprovada para as futuras funções de IA; esta fatia não implementa geração.

`ProviderAccess` é o grupo de casos de uso públicos desta integração; `AccessProvider` e `CredentialStore` delimitam provedor e armazenamento substituíveis. A interface recebe apenas `AccessState`, sem tokens. A integração não altera o esquema Room, dependências Gradle, permissões ou identidade do aplicativo.

## Fluxo e proteção

- O host opaco `urn:uuid:` é guardado antes do primeiro login. Somente o primeiro registro usa `dynamic_agent_client` e `agent_name_hint=VoxLibris`. O cliente emitido é conservado para reconectar a mesma conta, inclusive após código expirado, remoção local ou revogação. A identidade validada fica associada a esse cliente; não há importação de credenciais de outro aplicativo.
- Cada tentativa tem state, nonce e PKCE S256 novos, com 32 bytes de aleatoriedade por valor. O listener liga apenas em `127.0.0.1`, em porta disponível, antes de abrir o navegador. O callback usa exatamente `/auth/callback`; a mesma URI completa é enviada na autorização e na troca. Parâmetros duplicados, state divergente e mudança do cliente selecionado são rejeitados. O listener tem limites de entrada/tempo e não reflete parâmetros na resposta.
- O retorno recebido não troca o código em segundo plano. O leitor volta ao aplicativo e toca em Concluir conexão. Tentativa, código e verificador ficam somente em memória; a janela é de até 10 minutos. Rotação preserva o ViewModel; encerramento do processo exige nova tentativa. Não persistir esses valores em saved state, logs, intents ou backup.
- O ID token precisa ter assinatura RS256 válida com JWKS oficial, issuer, audience, validade e nonce esperados. Na reconexão, o subject deve corresponder à identidade selecionada. Só depois da validação a nova credencial substitui a anterior. Permissão para usar o plano é lida dos scopes retornados; identidade sem essa permissão mostra um estado próprio, com reautorização explícita. Uma concessão válida sem `offline_access` pode não ter refresh token: o login é conservado sem habilitar renovação ou revogação de sessão renovável no app; remoção local e desconexão nas configurações do ChatGPT continuam disponíveis. A aceitação do aviso de uso do plano é guardada para não reapresentá-lo em toda conexão.
- Renovação é manual e serializada no grupo de casos de uso. Usa o cliente emitido, refresh token atual e resource, sem scope adicional. Substitui tokens/validade/scopes juntos. Falha temporária conserva a sessão; erro terminal de refresh remove tokens inutilizáveis e pede reconexão. Se a gravação falhar após receber a substituição, ela fica pendente em memória, com uso bloqueado, para uma tentativa explícita de guardar novamente sem consumir o refresh antigo. Se o processo encerrar antes da gravação, pode ser necessário reconectar.
- Revogação confere o endpoint no discovery oficial e aceita HTTP 200 vazio. Só a confirmação permite apresentar revogação confirmada. Em falha, tokens permanecem disponíveis para tentativa explícita posterior; a interface oferece a alternativa de remoção local e desconexão pelo ChatGPT. Não há repetição automática.
- Apagar credenciais locais remove tokens, cancela a tentativa pendente e conserva o host/registro de conta para reconectar. Não chama o provedor. Se o cofre não puder ser aberto, a remoção explícita apaga o arquivo/chave inacessíveis e exige novo registro. Nenhuma dessas ações apaga acervo ou perfil.
- O cofre usa AES-256-GCM do sistema, nonce aleatório, AAD vinculada à chave e escrita com `AtomicFile`. A chave fica no AndroidKeyStore e não é exportável; não se promete hardware específico. Arquivo cifrado em `noBackupFilesDir/siwc/credentials-v1`, fora de Room. `allowBackup=false` e as exclusões de cloud backup/transferência existentes continuam vigentes. A futura exportação manual também deve excluir esse diretório. Cofre inacessível não é substituído silenciosamente.
- O transporte admite somente os endpoints HTTPS documentados de `auth.openai.com`, sem redirecionamentos, com timeouts e limite de resposta de 256 KiB. Não aceita destinos fornecidos por tokens/callbacks e não implementa `/responses`, `/models`, API key ou outra cobrança. Não há logs de URL de autorização, respostas ou credenciais. Os marcadores presentes nos testes são fictícios.

## Fontes e condições conferidas em 26/10/2026

A rota documentada é para aplicativos open source e locais; aplicações pagas/remotamente hospedadas têm condições próprias. O registro direto não exige segredo de cliente nem chave de parceiro. Elegibilidade, concessão e limites dependem da conta/workspace e do provedor; o ensaio anterior não garante acesso para toda conta. A documentação atual mantém o resource `https://api.openai.com/v1` e o grant OAuth público.

- [Visão geral e host](https://developers.openai.com/siwc/token-sharing-open-source).
- [Registro, callback, PKCE, identidade e permissão](https://developers.openai.com/siwc/token-sharing-open-source/sign-in).
- [Renovação, armazenamento e revogação](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions).
- [Tokens e validades](https://developers.openai.com/siwc/token-sharing-open-source/token-reference).
- [Erros e recuperação](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery).
- [Limitações da rota](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations).
- [UX e controles de uso](https://developers.openai.com/siwc/ui-ux-guidelines), [formatos do botão](https://developers.openai.com/siwc/website) e [logo oficial](https://developers.openai.com/assets/siwc/sign-in-buttons/chatgpt-logo-white.svg), convertido sem alterar o path para VectorDrawable.

O discovery público foi consultado sem credenciais e confirmou issuer `https://auth.openai.com`, endpoints `/api/accounts/authorize`, `/api/accounts/oauth/token`, `/api/accounts/oauth/revoke`, JWKS `/.well-known/jwks.json` e RS256. Essa consulta não é evidência de concessão, renovação ou revogação reais nesta versão.

As decisões de [#12](https://github.com/rhlambertucci/voxlibris/issues/12) preservam os limites documentados em [#21](https://github.com/rhlambertucci/voxlibris/issues/21). `store:false` não demonstra retenção zero nem ausência de treinamento nesta rota. Revogar sessão e apagar tokens locais não demonstram exclusão de prompts já enviados. Opt-out, retenção e exclusão não recebem garantias importadas de outras modalidades da API. A tela explica essas incertezas e o controle de créditos para apps, sem presumir saldo ou prometer ausência de cobrança apenas por conectar.

## Verificação e limites

Testes de regras: `ProviderAccessTest`, com provedor/armazenamento controlados e tempo determinístico, pelos casos de uso públicos. Inclui conexão explícita, ausência de pedidos passivos, validade local, renovação concorrente/rotativa, falha temporária/terminal, falha de gravação, identidade divergente, código expirado, concessão sem plano, cancelamento, revogação e remoção.

Verificações Android distintas: `SiwcAccessTest` usa TCP loopback real, JSON Android e RSA fictício, substituindo somente HTTP do provedor; confere PKCE, parâmetros, assinatura/claims adulterados, erros e revogação vazia. `AccessCredentialsTest` usa arquivos e AndroidKeyStore reais, verificando cifragem, chave não exportável, reabertura, integridade e remoção. `AccessUiTest` usa Compose, Room e cofre reais com navegador/provedor controlados; percorre temas Papel/Noturno e fonte 130%, restauração da composição durante a tentativa, aviso do plano, falhas e preservação dos dados locais. Restauração de composição não equivale a reinício do processo nem aceite físico.

Comandos, a partir de `android/`:

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests br.com.voxlibris.access.ProviderAccessTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest --console=plain
```

Nenhum login, credencial do leitor, inferência ou gasto real foi usado nesta implementação. O ensaio histórico de [#20](https://github.com/rhlambertucci/voxlibris/issues/20) é evidência do protótipo, não desta versão. Backup/transferência reais, distribuição e aceitação física permanecem distintos das verificações acima.

Resultado final local em 26/10/2026: 43 testes unitários passaram, incluindo 12 de `ProviderAccessTest`; a suíte instrumentada completa passou em 41/41 no emulador API 36 após a correção da revisão interna. Dez testes Android são específicos desta fatia, incluindo concessão parcial sem refresh token no adaptador, sua guarda real e a interface sem renovação indevida. `lintDebug`: zero erros, 11 avisos (versões/alvo, ícones preexistentes e sugestão de KTX); nenhum aviso foi suprimido. APK de desenvolvimento e APK de testes compilados. As capturas dos dois temas são geradas em `files/qa` e foram inspecionadas com fonte 130%.

## Aceite no S24 FE Android 16 — pendente

Sem login: atualizar com a assinatura existente; em modo avião, conferir Perfil/Acervo e editar dados locais. Percorrer Conexão para IA e seus avisos nos dois temas, com fonte ampliada, teclado e navegação. Conferir que apenas abrir a tela não inicia tentativa ou consulta ao provedor. O cancelamento de tentativa é verificado no ensaio autorizado abaixo.

Em ensaio com autorização explícita específica: conferir o nome VoxLibris no navegador, recusar consentimento e retornar; depois autorizar, voltar e concluir em primeiro plano. Conferir conta/estado e aviso de uso do plano sem catálogo ou inferência. Verificar rotação e encerramento/reabertura, renovação manual, expiração e falha de rede; revogar e conferir a confirmação, depois apagar apenas credenciais para comparar o alcance. Preservar dados do acervo/perfil. Não extrair o cofre ou tokens. Qualquer inferência futura exige autorização separada, prévia do resumo e limites de consumo.

## Revisão interna

Skill `code-review`, dois agentes em paralelo, base `caa9ea1` e implementação `b67a611`. Os relatórios abaixo são da revisão interna desta execução. Não comprovam a auditoria independente em outra thread exigida antes de PR. As correções foram realizadas pelo implementador e verificadas pelos testes; não houve nova revisão externa nem abertura de PR.

## Standards

Nenhum achado acionável no diff `caa9ea1...b67a611`.

A mudança respeita o escopo protegido do `AGENTS.md`, mantém a integração separada do acervo e não introduz backend, permissões, dependências ou migrações. Os testes distinguem casos de uso com dublês das verificações reais de armazenamento/Android; a documentação preserva os limites do emulador e do aceite físico.

Não foi identificada violação documentada nem aplicação suficientemente fundamentada dos code smells para recomendar refatoração nesta fatia. `git diff --check` passou. Revisão somente de leitura, sem repetição dos testes pelo revisor.

Standards: zero achados; nenhuma violação bloqueante identificada.

## Spec

Um achado recomendado (P2), no commit revisado: concessão parcial sem `offline_access` era tratada como identidade inválida. A #31 exige expor estado e falhas com próxima ação. O adaptador exigia `refresh_token` antes de validar identidade/scopes. Uma resposta com ID token válido e scopes de identidade, sem refresh token, terminava em `INVALID_IDENTITY`, sem chegar a `PLAN_DISABLED`. A documentação orienta conservar o login quando falta permissão do plano e só garante refresh token quando `offline_access` foi concedido: [erros e recuperação](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery), [referência de tokens](https://developers.openai.com/siwc/token-sharing-open-source/token-reference).

O teste anterior com dublê fornecia refresh token e não cobria essa resposta no adaptador. O revisor recomendou aceitar a concessão parcial válida, oferecer reautorização, não disponibilizar renovação sem sessão renovável e acrescentar o caso Android do adaptador. Nenhum outro desvio concreto da #31 ou ampliação indevida de escopo foi identificado. Aceite físico/login real permanecem explicitamente pendentes.

Destinação: corrigido pelo implementador. O refresh token passou a ser opcional quando a concessão inicial não contém `offline_access`; identidade, assinatura e claims continuam obrigatórios. O cofre conserva/reabre essa concessão, e a interface oferece reautorização/remoção e orienta desconexão pelo ChatGPT, sem disponibilizar renovação ou revogação de sessão renovável ausente. O caso do adaptador foi reproduzido falhando antes da correção e passou depois. Os casos de uso verificam ausência de chamadas indevidas; um percurso Compose + cofre real verifica a apresentação e a remoção do login parcial.

Resultado dos eixos: Standards zero achados; Spec um recomendado, corrigido e coberto por regressão. A revisão independente futura deve conferir também esta correção.
