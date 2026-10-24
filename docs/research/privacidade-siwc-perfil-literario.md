# Privacidade do perfil do leitor na rota SIWC

Pesquisa documental para [VoxLibris #21](https://github.com/rhlambertucci/voxlibris/issues/21). Consulta: **24/10/2026**. Escopo: registro próprio Sign in with ChatGPT (SIWC), plano pessoal, OAuth e API pública Responses. Não houve login, inferência, envio de dados reais, alteração de conta, contato com fornecedores ou gasto nesta pesquisa.

## Conclusão para decisão

**A documentação permite identificar controles técnicos, mas não fechar documentalmente o regime de retenção e treinamento desta combinação específica.** As páginas SIWC consultadas explicam autorização e inferência, sem declarar prazo completo para entradas, saídas e registros de segurança nem vincular explicitamente esse fluxo ao controle de treinamento do ChatGPT. Isso é uma lacuna de demonstração nas fontes examinadas, não evidência de que o serviço treina, deixa de treinar, permite ou proíbe este uso. [S1–S5, S8–S10]

**Fato:** `store:false` é obrigatório no fluxo HTTP SIWC. **Inferência limitada:** reduz persistência funcional da conversa; não constitui promessa de ausência de cópias, análise de segurança, treinamento ou associação à conta. Não há base suficiente nesta pesquisa para prometer ao leitor “nada fica”, “apaga em 30 dias” ou “não será usado para treinamento” para seu perfil real nessa rota. [S3, S4, S8, S11]

**Decisão humana pendente:** aceitar explicitamente essas incertezas para um envio futuro mínimo; adiar dados reais até esclarecimento documental específico; ou avaliar separadamente outra rota. Este relatório não concede consentimento nem escolhe a alternativa. Livros, arquivos EPUB/PDF e trechos continuam excluídos dos envios autorizados, conforme o ticket. [S0]

## Método e ponto de partida

Foram lidos o corpo de #21 via `gh`, o comentário de aceite de #20 e o relatório no commit `3d928cb31215a4396a0f6be9ea8c28712d52a5b5`. Esse registro relata pedido exclusivamente sintético com `store:false`, renovação e revogação; seu aceite não abrange dados reais nem privacidade integral. Não se repetiu a prova técnica nem se copiaram artefatos ou credenciais. O vocabulário segue `GLOSSARY.md`: **perfil do leitor** significa preferências e informações de leitura, não a conta OAuth. [S0, S12]

A investigação abriu fontes primárias de OpenAI Developers, ChatGPT Learn, Help Center e políticas OpenAI. Foram feitas buscas específicas por SIWC associado a privacidade, retenção e treinamento, além da leitura de overview, registro, sessões, modelos e limitações. As versões Markdown oficiais de algumas páginas foram lidas por HTTP público quando a ferramenta de navegação não aceitava `text/markdown`. As datas abaixo são de consulta; datas editoriais só são atribuídas quando exibidas. Não se inferiu vigência contratual individual a partir de resultados de busca.

Rótulos usados: **Fato** = afirmação explicitamente documentada, dentro do escopo da fonte; **Inferência** = conclusão analítica identificada; **Incerteza** = relação ou comportamento não estabelecido. Política de outro produto é contexto comparativo, não garantia herdada pelo VoxLibris.

## O que as fontes específicas SIWC estabelecem

- **Fato:** uso do plano é uma permissão adicional à identidade. O registro dinâmico vincula o cliente ao usuário/workspace; não concede acesso às conversas ou a outro contexto da conta. **Inferência:** retirar nome do prompt não torna o pedido anônimo perante o provedor, pois há autenticação e registro associados. [S1]
- **Fato:** o guia de registro próprio dispensa segredo de cliente e chave de parceiro; o fluxo de inferência usa bearer OAuth em `https://api.openai.com/v1/responses`, com `store:false` e `stream:true`. O nome `api_key` em um exemplo de SDK pode receber o token OAuth; isso não transforma a credencial em chave de plataforma. [S2, S3]
- **Fato:** HTTP exige contexto em `input`; não admite `conversation`, `background`, `previous_response_id` nem `prompt_cache_retention` nessa rota. A continuidade WebSocket não oferece armazenamento persistente da conversa. **Inferência:** reenviar histórico por conveniência amplia a exposição; deve-se selecionar apenas o contexto necessário. Isso não mede retenção interna do provedor. [S4]
- **Fato:** a página de identidade descreve coleta pela OpenAI de dados de conta, aplicação/autorização e sinais técnicos, como IP e identificadores de sessão. Isso é separado da informação liberada ao aplicativo. **Incerteza:** essa página não fixa duração de retenção desses registros nem dos prompts de inferência SIWC. [S5]

## Treinamento: políticas próximas, sem equivalência demonstrada

**Fato geral da API Platform:** a página Your data afirma que dados enviados à API não são usados para treinamento por padrão, salvo adesão explícita. Ela distingue estado de aplicação de logs de abuso, que podem conter prompts/respostas e durar até 30 dias, com exceções legais e de proteção contra danos. ZDR/MAM dependem de aprovação e configuração de organização/projeto. A mesma página descreve retenção funcional padrão de Responses quando `store` é omitido/verdadeiro e possíveis caches de até 24 horas. **Incerteza:** não explicita como essas regras se vinculam ao registro dinâmico SIWC com plano pessoal. O endpoint compartilhado favorece essa leitura, mas não basta para certificá-la. Não se atribuem esses prazos nem ZDR ao VoxLibris. [S8]

**Fato geral de ChatGPT/Codex:** Data controls documenta compartilhamento habilitado por padrão em workspaces pessoais Free/Plus/Pro e opt-out por `Improve the model for everyone`. Diz expressamente que o controle também alcança tarefas Codex; há controle separado `Include environments`. Não identifica explicitamente pedidos de um cliente SIWC independente como tarefas Codex. **Incerteza:** consumir a franquia Codex/Work não demonstra herdar sua classificação de dados. Temporary Chat também não é um modo documentado deste pedido HTTP. [S9, S6]

**Fato geral dos serviços individuais:** a FAQ de treinamento oferece opt-out por Data controls ou Privacy Portal; feedback voluntário pode permitir uso da conversa associada mesmo após opt-out. **Inferência:** é razoável o leitor revisar seu opt-out antes de qualquer decisão futura, mas não apresentá-lo como prova de cobertura SIWC. Sem documentação adicional, permanece desconhecido se o fluxo honra esse controle, qual é seu padrão e se existe outro ajuste aplicável. Não se alterou nem verificou a conta. [S10]

## Retenção, exclusão e revogação não são o mesmo controle

**Fato funcional de Responses:** a documentação de estado de conversa diz que objetos Response ficam salvos por 30 dias por padrão para recuperação e que `store:false` desabilita esse comportamento. **Inferência:** esse parâmetro trata dessa persistência; não responde sozinho por retenção de logs, metadados ou treinamento. Uma resposta ter ID e concluir com sucesso não prova retenção zero. [S11]

**Fato SIWC:** ao sair, o cliente deve parar pedidos, tentar revogar a sessão renovável no endpoint publicado pelo discovery e limpar tokens locais. HTTP 200 vazio também pode ocorrer para token já inválido. Falha de rede sem confirmação deve ser informada; revogar a sessão não exclui o cliente registrado. **Incerteza:** não há nessa instrução promessa de apagar conteúdo já enviado. [S7]

**Fato dos controles de conexão:** desconectar e apagar informações já recebidas pelo app são ações distintas. Sair do app, isoladamente, não encerra a autorização de uso do plano. Há controles de conexão e de consumo em Settings, sujeitos à disponibilidade da conexão. **Inferência:** limites de uso/créditos controlam consumo, não retenção ou treinamento. [S6]

**Fato da política geral para fora de EEE/Reino Unido/Suíça/EUA:** prevê retenção conforme finalidade; após exclusão, remoção em até 30 dias com exceções, inclusive segurança, obrigações legais e conteúdo previamente desidentificado. Prevê processamento internacional e direitos/solicitações de privacidade. Exclui conteúdo processado em nome de clientes de ofertas empresariais como API. **Incerteza:** a política não resolve por si qual enquadramento vale para inferência SIWC com plano pessoal. Portanto esse prazo não é SLA de exclusão para o perfil enviado. Apagar perfil local, excluir chat, revogar OAuth e excluir conta não são intercambiáveis. [S13]

## Terceiros e confirmação bibliográfica

**Fato contextual:** ChatGPT Search documenta consultas reescritas encaminhadas a parceiros de busca e políticas próprias desses parceiros. Não se transfere automaticamente sua descrição de IP, memória ou localização para a ferramenta de busca da API SIWC. **Fato SIWC:** web search depende do modelo e da política de conta/workspace; hosted MCP/connectors não são suportados nessa rota. [S14, S4]

**Incerteza de projeto:** os materiais delimitadores consultados não identificam qual fornecedor nem qual fluxo fará a futura confirmação bibliográfica. Assim, não foi estabelecido prazo de retenção, treinamento, localização, exclusão ou subprocessadores de um catálogo específico. Não se presume Google Books, Open Library ou outro serviço contratado/selecionado. [S0, S12]

**Recomendação, não implementação:** separar recomendação personalizada de conferência bibliográfica. Uma consulta futura de existência pode conter só título/autor/ISBN candidato, sem notas, histórico ou justificativa pessoal. Ainda pode revelar interesse por uma obra, especialmente em sequência. Antes de ativá-la, identificar destinatário, campos, credenciais, logs e política própria; avaliar também os dados que voltam ao modelo. Se busca automática receber o perfil inteiro, a minimização da consulta final não basta. Nenhuma consulta bibliográfica real foi feita nesta pesquisa.

## Controles verificáveis para uma etapa futura autorizada

Os itens abaixo são propostas para futura especificação/validação, não controles já implementados nem autorização de experimento:

1. Exibir destinatário, conta ativa, modelo e conteúdo exato antes do envio. Omitir identidade pessoal, arquivos do livro, trechos, dados de terceiros e histórico completo. Preferir um resumo curto escolhido pelo leitor; avisar que resumo e pseudonimização não tornam o pedido anônimo. A associação OAuth e o contexto exigido fundamentam essa limitação. [S1, S4]
2. Conferir `store:false`, `stream:true`, ausência de ferramentas/encadeamentos não aprovados e histórico mínimo com dublês sintéticos; não registrar perfil, tokens ou respostas pessoais em diagnósticos. A proteção de tokens e sua exclusão de logs são exigências documentadas SIWC. [S3, S7]
3. Permitir cancelar antes do envio e apagar perfil/cache/histórico local. Explicar que cancelamento após transmissão e exclusão local não garantem recolhimento remoto. Essa é uma consequência analítica da distinção entre transmissão, estado funcional e revogação, não promessa de exclusão do provedor. [S7, S11]
4. Orientar o leitor a revisar Data controls/Privacy Portal e, separadamente, conexão, uso e créditos, se decidir fazê-lo. Registrar somente a declaração necessária de configuração, sem capturar telas ou segredos. Deixar explícita a cobertura SIWC ainda não demonstrada do opt-out. [S6, S9, S10]
5. Distinguir “credencial local apagada” de “revogação remota confirmada”, mantendo visível uma falha de confirmação. Não apresentar nenhum dos dois como exclusão de prompts anteriores. [S7]

## Lacunas e alternativas para o coordenador

Permanecem sem resposta específica demonstrada para **cliente próprio + plano pessoal + Responses OAuth**:

- Se entradas e saídas são elegíveis para treinamento; qual padrão e qual controle efetivo da conta se aplica.
- Duração e finalidades de retenção de conteúdo, caches e metadados; exceções, acesso humano e associação ao usuário/host.
- Como localizar, exportar e pedir exclusão dos pedidos desta aplicação; prazo e alcance depois da revogação.
- Quais terceiros receberão conteúdo se uma ferramenta de busca ou catálogo bibliográfico for selecionado.

Essas lacunas resultam do confronto entre a documentação específica [S1–S7] e regras gerais de escopos diferentes [S8–S14]. Não demonstram comportamento oculto nem incompatibilidade inevitável.

**Opções proporcionais para decisão humana:** (a) manter dados reais locais e seguir descoberta com dados sintéticos; (b) autorizar posteriormente um resumo mínimo e explícito, aceitando as lacunas acima; (c) aguardar documentação específica ou, se futuramente autorizado, solicitar esclarecimento ao fornecedor; (d) avaliar outra rota com suas próprias condições de privacidade, custo e acesso. API por chave e plano empresarial exigiriam avaliação própria, não resolvem automaticamente esta pesquisa. Nenhuma opção foi acionada.

Para um eventual esclarecimento futuro, a pergunta deve nomear o fluxo exato, o bearer OAuth do registro dinâmico, o endpoint público, `store:false` e o plano pessoal; pedir regras para prompts, respostas, logs e caches, efeito do opt-out e exclusão/revogação. Um teste sintético de sucesso não conseguiria provar práticas internas de retenção ou treinamento. Não houve contato externo nesta sessão.

A entrega documental pode subsidiar #21 mesmo com conclusão inconclusiva sobre a política específica. A publicação do vínculo no ticket, a aceitação do risco, a decisão sobre dados reais e qualquer encerramento cabem ao coordenador/leitor; não foram executados aqui.

## Fontes primárias e datas

Todas consultadas em **24/10/2026**. Páginas mutáveis: os links não congelam sua versão. “Sem data editorial” significa que não foi identificada data explícita de publicação/atualização no corpo consultado, não que a fonte seja antiga. Não foram usadas respostas de fóruns como evidência.

- **S0 — Contexto de escopo:** [Issue #21](https://github.com/rhlambertucci/voxlibris/issues/21) e [#12](https://github.com/rhlambertucci/voxlibris/issues/12), lidas via `gh` em 24/10/2026.
- **S1 — SIWC específico:** [Overview](https://developers.openai.com/siwc/token-sharing-open-source), sem data editorial; seções Introduction e A client vs. an agent host.
- **S2 — SIWC específico:** [Registration and sign-in](https://developers.openai.com/siwc/token-sharing-open-source/sign-in), sem data editorial.
- **S3 — SIWC específico:** [Models and inference](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference), sem data editorial; seção Call the Responses API.
- **S4 — SIWC específico:** [Preview limitations](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations), sem data editorial; Responses API requirements.
- **S5 — Identidade SIWC:** [Sign in with ChatGPT](https://help.openai.com/en/articles/20001410-sign-in-with-chatgpt), página indicava atualização relativa “2 days ago”; seções Information shared e Privacy and data OpenAI collects.
- **S6 — Uso do plano/conexão:** [Using your ChatGPT plan in other apps and sites](https://help.openai.com/en/articles/20001542-using-your-chatgpt-plan-in-other-apps-and-sites), indicava “2 hours ago”; [ChatGPT Learn — SIWC](https://learn.chatgpt.com/docs/sign-in-with-chatgpt), sem data editorial. Usados para permissão, conexão e consumo, não para certificação de retenção.
- **S7 — SIWC específico:** [Accounts and sessions](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions), sem data editorial; End the renewable session e Credential security.
- **S8 — API Platform geral:** [Data controls in the OpenAI platform](https://developers.openai.com/api/docs/guides/your-data), sem data editorial; Types of data, Data retention controls e `/v1/responses`.
- **S9 — ChatGPT/Codex:** [Data controls in ChatGPT](https://help.openai.com/en/articles/7730893-data-controls-in-chatgpt), indicava “2 days ago”; opt-out, Codex, Temporary chat e exportação/exclusão.
- **S10 — Política geral de treinamento:** [How your data is used to improve model performance](https://help.openai.com/en/articles/5722486-how-your-data-is-used-to-improve-model-performance), indicava “4 days ago”; Services for individuals e Business services and managed workspaces.
- **S11 — Responses geral:** [Conversation state](https://developers.openai.com/api/docs/guides/conversation-state), sem data editorial; Data retention for model responses.
- **S12 — Evidência anterior do projeto:** [Aceite do ensaio #20](https://github.com/rhlambertucci/voxlibris/issues/20#issuecomment-6389104428) e [RESULTS.md no commit aceito](https://github.com/rhlambertucci/voxlibris/blob/3d928cb31215a4396a0f6be9ea8c28712d52a5b5/prototypes/openai-s24fe/RESULTS.md), relatório datado de 24/10/2026, lidos via `gh`; [Glossário na base deste checkout](https://github.com/rhlambertucci/voxlibris/blob/d3869e3/GLOSSARY.md).
- **S13 — Política geral:** [Privacy policy, versão Rest of World](https://openai.com/policies/row-privacy-policy/), atualização exibida **06/02/2026**; escopo, Retention e Your rights. Escolhida como contexto regional, sem verificar residência da conta nem concluir enquadramento contratual SIWC.
- **S14 — Busca no produto ChatGPT:** [Searching the web with ChatGPT](https://help.openai.com/en/articles/9237897-searching-the-web-with-chatgpt), indicava “4 days ago”; Information shared with search providers.
- **S15 — Termos SIWC:** [Sign in with ChatGPT Terms](https://openai.com/policies/sign-in-with-chatgpt-terms/), datados **29/09/2026**. Exigem segurança, processamento autorizado, aviso de privacidade e minimização; não fornecem prazo específico de retenção ou promessa de não treinamento para inferência. A responsabilidade do aplicativo não elimina a lacuna do provedor.

Os termos S15 reforçam a necessidade de aviso e decisão informada para o futuro perfil real; não são parecer jurídico nem aprovação de produção. Esta pesquisa preserva as restrições do ticket e não altera conta, código de produção, mapa ou issues.
