# Relatório do ensaio SIWC — VoxLibris no S24 FE

Data: 24/10/2026. Ticket: [Validar acesso OpenAI pelo VoxLibris no S24 FE](https://github.com/rhlambertucci/voxlibris/issues/20). **Resultado e limites aprovados pelo leitor; encerramento autorizado nesta sessão.**

## Resposta à pergunta

Foi possível registrar o próprio VoxLibris, concluir autenticação e permissão de uso do plano, consultar o catálogo e executar **um único pedido sintético** pela API pública OpenAI no S24 FE com Android 16, sem backend remoto do projeto, sem API key de plataforma e sem incorporar outro cliente.

O pedido com **GPT-6-Luna** recebeu `response.completed` e retornou **“Ensaio VoxLibris concluído.”** O serviço informou **20 tokens de entrada e 13 de saída**. O leitor confirmou previamente que o uso de créditos por apps estava desativado e autorizou explicitamente esse pedido. Não houve compra de créditos, ativação de API paga ou fallback implementado no APK. Não foram conferidos fatura, saldo de créditos nem percentual semanal no painel: a ausência de cobrança adicional tem como evidência a configuração declarada pelo leitor e a rota usada, não uma auditoria financeira.

Esse resultado comprova acesso técnico nesta conta/instalação e neste aparelho. **Não escolhe definitivamente o provedor/modelo de recomendações, não prova qualidade literária, confirmação bibliográfica ou privacidade integral e não autoriza envio do perfil real ou de livros.**

## Artefatos e reprodução

- Branch descartável isolada: `prototype/openai-s24fe`, baseada em `5e611c84b558f574c52eafcaf71c68cb60954b7f`. Sem PR, merge ou código de produção.
- [Roteiro e construção](README.md), [demonstração de estados](demo.html), [bancada de dublês](MainActivity.java), [protocolo real](RealActivity.java), [manifesto](AndroidManifest.xml), [exclusões de transferência/backup](res/xml/extraction.xml).
- Build: Microsoft OpenJDK 17.0.19, plataforma Android 36 e build-tools 36.0.0. Sem Gradle ou biblioteca adicional. Java na bancada não altera a escolha Kotlin/Compose de produção.
- Versão final executada: **0.4-resume-exchange**, package `org.voxlibris.siwclab`. SHA-256 do APK: `BA8B0A9AF81A2F02D57CF52B6267E4FFC36C332C4DE762E90172345FD697CBDF`. Assinatura debug verificada. minSdk 26 não amplia a garantia do produto.
- Alvo físico: **Samsung SM-S721B (S24 FE), Android 16**. Serial não publicado. O computador serviu para construção/instalação e observação ADB; OAuth e inferência rodaram no telefone, diretamente contra o serviço.
- Repetição futura precisa de nova autorização humana e de uma rodada separada: o marcador cifrado impede outro pedido nesta instalação. Não apagar a guarda para repetir silenciosamente.

## Autorizações e participação humana

1. A etapa sem credenciais foi executada e o leitor aprovou clareza do estado e retorno manual: **“Sim, aceitáveis para o experimento.”**
2. O leitor autorizou instalar a etapa real, registrar como VoxLibris, conduzir o login e consultar o catálogo, **sem inferência**. A autenticação foi conduzida por ele no navegador; o agente não inspecionou ou capturou essa tela.
3. Antes do pedido, o agente verificou que o APK ainda mostrava zero pedidos. O leitor respondeu **“Sim”** à confirmação conjunta de créditos para apps desativados e autorização de **um único pedido sintético com GPT-6-Luna, sem dados de leitura**. A frase que o leitor havia escrito antes não foi tomada como autorização nem como resultado do serviço.
4. O agente selecionou GPT-6-Luna no catálogo, conferiu o diálogo com modelo e texto exatos e acionou uma vez o envio. Não houve segundo pedido.

Após receber o relatório consolidado, o leitor respondeu **“Sim”** à aprovação do resultado com os limites registrados e à autorização de encerramento. Essa aprovação foi obtida separadamente da autorização do pedido sintético; não autoriza enviar dados reais ou novos pedidos.

## Evidências observadas

### Dublês e primitivas locais

- HTML independente inspecionado em 728 px e 390 px, sem mensagens de console; detector mecânico sem achados. Cinco percursos: retorno repetido, recusa/invalidez, morte do processo, código expirado e falha após deltas.
- Emulador Android 16 x86_64: navegador externo/loopback, callback aceito, client ID divergente rejeitado, recusa/state incorreto sem troca adicional e código expirado com registro conservado. Emulador não foi tomado como comprovação do Samsung/ARM64.
- No S24 FE: callback fictício aceito; recusa e state incorreto encerraram tentativa sem troca; código expirado fictício conservou registro. Recriação da Activity preservou tentativa; force-stop/reabertura descartou a tentativa antiga.
- Marcador fictício cifrado/relído com AES-GCM/AndroidKeyStore e AtomicFile em noBackupFilesDir. Isso exercita primitivas, não prova proteção por hardware ou resistência integral a extração pelo processo autorizado.
- O verificador OIDC aceitou um token fictício RS256 e rejeitou 6/6 alterações: issuer, audience, identidade, nonce, expiração e assinatura. Erros 401/403/429, stream interrompido/incomplete/falha após deltas foram simulados; os limites reais não foram exauridos para provocar falhas.

### Registro, retorno e credenciais reais

- Callback do próprio registro VoxLibris recebido; client ID emitido conservado antes da troca. Nenhum identificador de outro cliente foi usado. Host próprio estável guardado no aparelho.
- O fluxo que instalou a credencial verifica RS256/JWKS oficial, issuer, audience, expiração, nonce, identidade anterior quando existente e scope `chatgpt.tokens.use.direct`.
- Estado observado: **“Concessão recebida e identidade verificada; credencial cifrada no aparelho.”** Nenhum token/ID real foi impresso ou puxado do cofre pelo ADB.
- Force-stop e reabertura: credencial relida do cofre; catálogo autenticado consultado novamente sem novo login. Persistência atômica foi exercitada, mas não houve teste de queda de energia ou restauração/transferência.
- Catálogo exibiu, na ordem do servidor: GPT-6.1-Sol, GPT-6-Astra, GPT-6-Sol, GPT-6-Luna, GPT-5.6-Sol, GPT-5.6-Terra e GPT-5.6-Luna. O slug correspondente ao modelo escolhido veio desse catálogo; não foi inventado um identificador de modelo.

### Pedido único, consumo e encerramento da sessão

- Endpoint: `POST https://api.openai.com/v1/responses`, bearer OAuth, modelo escolhido do catálogo, input em array, `store:false`, `stream:true`.
- Texto exclusivo: `Responda somente: Ensaio VoxLibris concluído.` Sem perfil, livros, EPUB/PDF, trechos, ferramentas, anexos ou histórico.
- Antes: **0 pedidos / Nenhum pedido**. Depois: **1 pedido / Concluído (pedido sintético)**, evento **response.completed**, **20 tokens de entrada / 13 de saída**, resposta exata **Ensaio VoxLibris concluído.**
- Consumo acima é o usage retornado pelo serviço; não é percentual da franquia, custo financeiro ou garantia de tokens por lista literária. Painel antes/depois e fatura não foram conferidos.
- Renovação manual posterior: **“Renovação validada e gravada atomicamente; nenhum pedido de inferência.”** Contador continuou em 1. Valores de refresh tokens não foram comparados ou expostos; não se certifica rotação em cada resposta.
- Revogação: **“Revogação confirmada; tokens locais apagados. Registro conservado.”** Estado final: **sem credencial**, contador 1. Trata-se do sucesso interpretado pelo cliente no endpoint de revogação; não houve tentativa de reutilizar bearer/refresh antigo depois da exclusão.
- A sessão de teste foi encerrada. O registro do cliente/host e o marcador que impede segundo pedido permanecem no cofre; não são tokens de acesso. A revogação não foi tratada como exclusão do cliente cadastrado.

## Falha descoberta e correção necessária no Android

Duas trocas reais iniciadas no callback, enquanto o navegador estava visível, falharam com UnknownHostException. O DNS do sistema e as chamadas públicas no próprio APK funcionaram em primeiro plano. POST público sem código/token respondeu em saída curta ao fundo; após **20 s** no fundo, reproduziu a falha. O Android mostrou estado LAST_ACTIVITY e bloqueio efetivo **APP_BACKGROUND** para o APK, mesmo com a restrição global de dados em segundo plano reportada como desativada. Nenhuma configuração do aparelho foi alterada.

A correção recebe/valida o callback, conserva o registro e mantém código/verificador/nonce apenas em memória até a tela real voltar ao primeiro plano. A versão 0.3 comprovou a fila com chamada pública ao concluir manualmente. A janela inicial de 3 min expirou em uma rodada; a versão 0.4 ampliou para 10 min e passou a concluir automaticamente após retomar a tela. Uma conferência pública foi interrompida por encerramento **remove task**, registrado como tal; não se atribuiu a ação a uma pessoa ou se contou o caso como sucesso. Depois, o fluxo OAuth real e a inferência tiveram êxito com a versão 0.4.

Esse bloqueio é evidência deste aparelho/configuração, não uma regra universal atribuída a todos os Android. Morte do processo descarta tentativa pendente e exige nova autorização, conservando o registro já emitido. O protótipo ainda precisa de endurecimento para produção, inclusive ergonomia de controles junto às barras do sistema.

## Política de dados e condições de consumo

As fontes SIWC examinadas distinguem identidade, permissão de uso do plano e controles de consumo. Usar o plano não concede acesso automático às conversas/memórias ChatGPT. O pedido deste ensaio foi exclusivamente sintético.

**Não foi estabelecido, pelas páginas SIWC consultadas, um contrato conclusivo de retenção/treinamento para o futuro perfil literário pessoal nesta rota.** `store:false` não foi interpretado como ZDR ou ausência de treinamento. Não transferir automaticamente políticas de organização API key ou de Codex para esse cliente. Antes de dados reais, essa lacuna precisa de uma decisão fundamentada e consentimento específico.

A página oficial atual mostra controle de créditos para apps após esgotar a franquia. O leitor confirmou que estava desativado antes de autorizar o pedido. Ausência de fallback no código não basta para provar a política de cobrança da conta. O ensaio não ativou créditos nem estabeleceu preço, franquia garantida ou custo por recomendação.

## Limites e continuidade

- Prova restrita à conta, instalação, modelo do pedido e S24 FE Android 16 observados. Sem garantia para 4 GB, outros aparelhos, distribuição ampla ou condições futuras do serviço.
- Não avaliou recomendação literária, veracidade bibliográfica, spoilers, satisfação ou eficiência do perfil; recomendações continuam obrigatórias na primeira versão.
- Não validou envio de dados reais, política integral de retenção/treinamento, limite semanal/creditício pelo painel, fatura, backup/transferência real, rotação física completa, expiração natural de acesso ou todas as falhas de rede/stream reais.
- Código e armazenamento da bancada não são implementação ou auditoria de produção. Nenhuma dependência relevante foi adotada; licenças do OpenCode/DevKit não foram assumidas para código copiado, pois não houve incorporação desses projetos.
- A consolidação deve preservar essas pendências em [Consolidar critérios de aceite e limites da primeira versão](https://github.com/rhlambertucci/voxlibris/issues/12), graduando as decisões/ensaios adicionais necessários antes de uma Spec. Este relatório não resolve aquela questão pelo leitor.

**Parecer humano final:** resultado aceito como comprovação de acesso técnico autorizado com pedido sintético, preservando os limites acima; encerramento deste ticket aprovado expressamente. O mapa recebe somente o resumo e o contexto para esta resolução. As pendências da consolidação permanecem em escopo.

## Fontes primárias

Reconsultadas em 24/10/2026, além da [pesquisa de origem](https://github.com/rhlambertucci/voxlibris/blob/e7a3e756ea23e889f80dcdc3b4baabf98a958167/docs/research/integracao-opencode-android.md):

- [Registro e sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in), [modelos/inferência](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference), [limites da preview](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations) e [contas/sessões](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions).
- [Cookbook SIWC](https://developers.openai.com/cookbook/articles/sign-in-with-chatgpt), [uso/limites e controle de créditos](https://learn.chatgpt.com/docs/sign-in-with-chatgpt).
- [Discovery público](https://auth.openai.com/.well-known/openid-configuration), consultado sem autenticação, usado para localizar a revogação.
- [Keystore Android](https://developer.android.com/privacy-and-security/keystore), [Auto Backup](https://developer.android.com/identity/data/autobackup) e [ciclo de vida de processos](https://developer.android.com/guide/components/activities/process-lifecycle).