# Integração de IA e verificação bibliográfica no VoxLibris

Pesquisa para [Investigar acesso à IA por OpenAI e OpenCode Zen para recomendações](https://github.com/rhlambertucci/voxlibris/issues/3), vinculada ao [Mapa de decisões — VoxLibris para Android](https://github.com/rhlambertucci/voxlibris/issues/1).

**Data de consulta de todas as fontes: 23/10/2026.** Preços em USD; não incluem conversão cambial, tributos ou tarifas locais. Documentação e catálogos podem mudar. Datas de publicação/atualização são informadas quando a fonte as explicita; a data de consulta não significa data de publicação.

## Resposta à pergunta

Há uma integração geral documentada pela OpenAI para gerar texto e analisar preferências: a API, com cobrança própria por uso e credenciais próprias. Existe também um caminho oficial recente para usar plano ChatGPT em clientes elegíveis, **Sign in with ChatGPT**, que não deve ser confundido com reaproveitar tokens internos do ChatGPT/Codex. Sua adequação ao VoxLibris Android ainda requer confirmação de elegibilidade e ensaio do fluxo móvel. OpenCode Zen oferece acesso HTTP fora do aplicativo OpenCode; a documentação atual o apresenta no OpenCode Console, mas há restrições e ambiguidades contratuais que impedem afirmar autorização irrestrita para um recomendador literário. As evidências estão detalhadas abaixo; nenhuma alternativa foi adotada.

Para conferir livros, Open Library, Google Books e Wikidata disponibilizam interfaces oficiais. Sua disponibilidade técnica não equivale a licença irrestrita sobre capas, nem comprova cobertura de edições brasileiras. É necessário distinguir obra de edição e registrar a procedência dos dados.

## Escopo e natureza da evidência

- **Premissas recebidas:** aplicativo pessoal Android, perfil local sem login, recomendações/análise online, independência integral do computador e preferência por projetos abertos. Samsung S24 FE disponível; mínimo pretendido de 4 GB de RAM. Biblioteca e narração offline permanecem requisitos do mapa, mas esta pesquisa não avalia vozes, áudio, importação ou arquitetura.
- **Documentação:** afirmações dos responsáveis pelas APIs, preços, termos e políticas. Não são medições independentes de disponibilidade, segurança ou qualidade.
- **Observações diretas:** consultas públicas, sem credenciais, ao catálogo de modelos OpenCode e a dois endpoints bibliográficos Open Library. Resultados limitados à data e às consultas descritas.
- **Inferências/propostas:** identificadas como tais; não constituem decisões do usuário.
- **Não medido:** qualidade das recomendações, latência, consumo real, RAM, bateria, compatibilidade Android e naturalidade de voz. Não houve inferência paga, instalação de dependências, criação de conta ou obtenção de segredos.

Foram consultados as skills research, wayfinder e OpenAI Docs, as instruções locais fornecidas por caminho absoluto, o mapa e a Issue via `gh`. Grilling/domain-modeling foram consultadas conforme Notes do mapa; esta atividade AFK não substitui escolhas humanas nem cria glossário/ADR.

## 1. Assinatura, provedor e modelo são coisas diferentes

**Assinatura** compra permissões/franquias de um produto. **Provedor/gateway** recebe a requisição e aplica autenticação, cobrança e tratamento de dados. **Modelo** é a opção de inferência identificada na requisição. Assim, `gpt-6.1-sol` via OpenAI e via OpenCode não implica a mesma conta, política de retenção, disponibilidade ou cobrança. A lista em MODELOS.md autoriza candidatos de pesquisa; não comprova acesso da conta nem seleciona um deles para o produto.

O preço por tokens da API é separado do uso incluído em assinatura. Na página oficial consultada, ChatGPT Plus custa US$ 20/mês; Pro tem opções de US$ 100, US$ 200 e US$ 500/mês. Esses valores **não compram saldo genérico da API**. [OpenAI — preços de planos e distinção da API](https://learn.chatgpt.com/docs/pricing).

### OpenAI API com cobrança por uso

**Documentação:** a API HTTP aceita bearer de API key ou token temporário de workload identity federation. A documentação proíbe expor API keys em código de clientes, inclusive aplicativos, e orienta carregá-las no servidor. Federação de identidade de workload não é um benefício da assinatura pessoal nem login genérico de consumidor. [OpenAI — autenticação](https://developers.openai.com/api/reference/overview).

O quickstart documenta geração de texto pela API. Function calling permite que a aplicação forneça dados externos ao modelo; Structured Outputs permite saída conforme esquema. Isso oferece mecanismos para analisar avaliações e produzir candidatos/justificativas, **sem comprovar precisão bibliográfica ou aderência ao gosto do leitor**. Conformidade com JSON não verifica existência de livro. [Quickstart](https://developers.openai.com/api/docs/quickstart), [function calling](https://developers.openai.com/api/docs/guides/function-calling), [saídas estruturadas](https://developers.openai.com/api/docs/guides/structured-outputs).

**Implicação, sem escolher arquitetura:** HTTP não exige o computador pessoal ligado. Entretanto, não se deve concluir que inserir uma chave duradoura no APK seja o caminho recomendado oficialmente, nem presumir exceção para uso pessoal. Resolver a proteção de credenciais é uma decisão posterior; um serviço remoto também seria escolha arquitetural, não requisito já aprovado por esta pesquisa.

### Uso oficialmente autorizado do plano ChatGPT

**Documentação atual:** Sign in with ChatGPT separa identidade de permissão para usar o plano. A OpenAI anuncia uso elegível de Plus/Pro em apps participantes e fluxo para clientes abertos; clientes privados selecionados e parceiros comerciais têm condições próprias. O quickstart descreve disponibilidade limitada para parceiros comerciais e abertura do uso de plano a parceiros open source. Preferir código aberto não torna automaticamente o VoxLibris elegível. [OpenAI — quickstart SIWC](https://developers.openai.com/siwc/quickstart).

O guia cobre apps abertos e hospedados localmente; para apps pagos ou hospedados remotamente, direciona ao processo de interesse/aprovação. Há registro dinâmico de cliente e identificador persistente do ambiente local. [OpenAI — visão geral do uso de plano](https://developers.openai.com/siwc/token-sharing-open-source).

O contrato técnico publicado inclui:

- OAuth Authorization Code com PKCE/S256, `state` e `nonce`; registro inicial com `client_id=dynamic_agent_client`, nome real do app e `ext_agent_host_id` persistente.
- Callback HTTP loopback em `127.0.0.1`, com listener iniciado antes do navegador; não substituir por `localhost` ou presumir autorização para outro tipo de callback.
- Identidade `openid profile email`; permissões adicionais `offline_access resource.invoke chatgpt.tokens.use.direct` para solicitar uso do plano.
- Troca do código em `https://auth.openai.com/api/accounts/oauth/token`, com o `client_id` emitido e PKCE; sem client secret nem API key do parceiro. Validar ID token e escopos realmente concedidos; guardar/renovar credenciais de forma protegida.

Isso é um fluxo documentado próprio, não autorização para copiar credenciais de outro cliente. [OpenAI — registro e login](https://developers.openai.com/siwc/token-sharing-open-source/sign-in).

Para inferência, o fluxo usa `GET https://api.openai.com/v1/models` com o token autorizado, depois `POST https://api.openai.com/v1/responses`, bearer OAuth, modelo disponível à conta, `store:false` e `stream:true`. Deve consumir os eventos até `response.completed`; um stream iniciado pode terminar em falha/limite. A OpenAI explicitamente orienta não usar endpoints `backend-api` do ChatGPT. [OpenAI — modelos e inferência SIWC](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference).

É uma **preview com restrições**: exige histórico necessário no `input`; não permite, por exemplo, `background`, `conversation`, `previous_response_id` por HTTP ou `max_output_tokens`. Ferramentas hospedadas como file search e MCP não estão disponíveis nessa rota; web search depende do modelo e das políticas de conta/workspace. Portanto não presumir equivalência completa à API com chave. [OpenAI — limitações SIWC](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations).

O uso de apps consome a franquia existente de Codex/ChatGPT Work, sem criar franquia extra. Usuário pode definir limite por app e desconectar acesso. A permissão não entrega conversas/memórias do ChatGPT ao app. [OpenAI — funcionamento para o assinante](https://learn.chatgpt.com/docs/sign-in-with-chatgpt).

**Incerteza Android:** as fontes lidas não certificam um SDK/fluxo nativo Android para este recomendador nem aprovam seu cadastro específico. O cookbook publicado em **28/09/2026** exemplifica um app Electron local, não ensaio Android. [OpenAI — exemplo oficial](https://developers.openai.com/cookbook/articles/sign-in-with-chatgpt). HTTP/OAuth sugerem viabilidade técnica, mas isso é inferência: callback local, navegador, retorno ao app, renovação e elegibilidade devem ser verificados no celular. “Perfil sem login” continua possível como conceito local, porém esse caminho introduz conexão/autorização externa do ChatGPT e precisa ser aceito pelo usuário; não equivale a criar um sistema de contas VoxLibris.

### Retenção OpenAI

Para a **API da plataforma**, entradas não são usadas para treinamento por padrão, salvo adesão explícita. Logs de prevenção de abuso podem conter prompts/respostas e têm retenção padrão de até 30 dias, com exceções legais/de proteção. Responses tem armazenamento de estado por padrão ou com `store:true`; `store:false` não promete eliminar logs. Zero Data Retention/Modified Abuse Monitoring exigem elegibilidade e aprovação; há limitações por recurso e cache. [OpenAI — dados e retenção](https://developers.openai.com/api/docs/guides/your-data).

**Limite da conclusão:** não extrapolar automaticamente esse contrato de API para todo uso de plano SIWC. As páginas específicas consultadas exigem `store:false`, mas não estabelecem, por si, uma garantia integral de ausência de retenção/treinamento para a conta pessoal escolhida. Conferir controles e política aplicáveis à conexão antes de enviar perfil real. Expor preferências ao provedor é distinto de armazenar o perfil localmente.

## 2. OpenCode Zen / OpenCode Console

### Identidade atual e uso externo

**Observação documental:** `https://opencode.ai/docs/zen/` redirecionou para `https://opencode.ai/v2/docs/console/models/`. A página comercial ainda usa “Zen”. O Console se apresenta como serviço opcional de inferência, providers, cobrança e budgets, inclusive para um único usuário. OpenCode é o cliente/agente; Zen/Console é o serviço de acesso; modelos são opções desse serviço. [OpenCode — Console](https://opencode.ai/v2/docs/console/).

A página Zen diz que pode ser usado com outros agentes e descreve recarga de US$ 20 (+ US$ 1,23), com recarga automática de US$ 20 ao saldo cair a US$ 5. Isso documenta uso fora do OpenCode, mas o posicionamento é de agentes de programação. Não prova qualidade ou autorização específica para recomendação literária. [OpenCode — Zen](https://opencode.ai/zen).

### Endpoints e autenticação publicados atualmente

| Família | Endpoint de inferência do Console |
| --- | --- |
| OpenAI Responses | `POST https://opencode.ai/inference/openai/v1/responses` |
| OpenAI Chat Completions | `POST https://opencode.ai/inference/openai/v1/chat/completions` |
| Anthropic Messages | `POST https://opencode.ai/inference/anthropic/v1/messages` |
| Gemini | `POST https://opencode.ai/inference/google/v1beta/models/<model>:generateContent` |
| Catálogo | `GET https://opencode.ai/inference/v1/models` |

A documentação aceita `Authorization: Bearer <token>`, com chave pessoal ou de service account. Modelos pagos exigem autenticação; modelos gratuitos de chat podem dispensá-la. A família de API depende do modelo: não basta mudar o nome mantendo qualquer payload. Estes endpoints pertencem ao OpenCode, não são chamadas diretas ao provedor original. [OpenCode — Inference API](https://opencode.ai/v2/docs/console/api/inference/).

**Observação direta:** o [catálogo público OpenCode](https://opencode.ai/inference/v1/models) respondeu HTTP 200 sem autenticação em 23/10/2026. Entre os IDs retornados estavam `gpt-6.1-sol`, `gpt-6-luna`, `deepseek-v4.1-flash`, `glm-5.3-flash`, `gemini-3.8-flash` e `mimo-v2.6-flash-free`; o ID sem sufixo `mimo-v2.6-flash` não estava nessa lista avulsa. Catálogo não prova acesso pago, preço efetivo, qualidade ou sucesso de inferência. Não usei `owned_by` desse catálogo para atribuir autoria do modelo.

**Migração/incerteza:** referências antigas a `/zen/v1/...` não foram adotadas como contrato atual. A página legada em `docs.opencode.ai/docs/zen/`, encontrada no índice de busca, retornou 404 ao abrir. Não foi feita inferência para comprovar compatibilidade dos caminhos antigos ou dos atuais com uma chave paga.

### Restrições e retenção

Os [Termos OpenCode](https://opencode.ai/legal/terms-of-service), vigentes desde **15/08/2026**, limitam uso ao próprio interesse interno, incorporam termos adicionais e distinguem software aberto de serviços hospedados. Há cláusula que veda “automatically or programmatically extracts data or Output”, em tensão com a API programática documentada. Os termos também tratam de finalidades não razoavelmente pretendidas e permitem uso de conteúdo de contas não pagas para melhoria. Não encontrei exceção explícita para um app Android de livros. **Conclusão limitada:** chamadas externas são documentadas, mas autorização contratual para este caso não está suficientemente estabelecida; pedir esclarecimento ao fornecedor antes de depender dele. Não interpretar a cláusula isolada como prova de que toda chamada API seja proibida.

Na documentação de modelos, os provedores são apresentados como sem retenção/treinamento, **com exceções**: APIs OpenAI e Anthropic retêm requisições por 30 dias; Mistral segue política própria; versões gratuitas como MiMo podem usar dados para melhoria; endpoints NVIDIA gratuitos têm condições de trial e vedam dados pessoais/confidenciais. O documento situa modelos nos EUA e UE, enquanto a página Zen ainda diz somente EUA. Essa divergência impede prometer região única. [OpenCode — modelos, preços e privacidade](https://opencode.ai/v2/docs/console/models/).

A [política de privacidade OpenCode](https://opencode.ai/legal/privacy-policy), vigente desde **06/03/2026**, prevê retenção de dados pessoais pelo tempo necessário a seus fins e exceções legais/financeiras, sem prazo único para todos os dados. Assim, não confundir política do conteúdo de inferência com inexistência de dados de conta, cobrança e operação. A licença aberta do cliente não torna o serviço nem seus modelos automaticamente abertos ou gratuitos.

### Go é outra assinatura, com escopo próprio

OpenCode Go custa US$ 10/mês; Go Plus US$ 40/mês. São para workspace de um membro e têm limites por modelo, em janelas de 5 horas, semana e mês; uso extra pode consumir saldo avulso quando habilitado. A documentação exige tráfego típico de agente de programação, identificação própria e sessão estável em `x-opencode-session`. Portanto **não tratar Go como plano geral oficialmente adequado ao recomendador**. As condições de privacidade variam por modelo; o acordo ZDR DeepSeek é renovado mensalmente e o documento informa validade até **31/10/2026**. MiMo-V2.6-Flash pago em Go e MiMo-V2.6-Flash Free não têm o mesmo contrato. [OpenCode — Go](https://opencode.ai/v2/docs/console/go/).

## 3. Custos: tarifas observadas e estimativas, sem franquia presumida

Valores publicados por **1 milhão de tokens**, entrada sem cache/saída; seleção restrita aos candidatos de MODELOS.md, sem ranking de qualidade:

| Modelo/serviço | Entrada | Saída | Condição |
| --- | ---: | ---: | --- |
| GPT 6.1 Sol — OpenAI API Standard | US$ 2,00 | US$ 10,00 | API avulsa |
| GPT 6 Luna — OpenAI API Standard | US$ 0,10 | US$ 0,50 | API avulsa |
| GPT 6.1 Sol — OpenCode Console | US$ 2,00 | US$ 10,00 | Faixa até 272 mil tokens |
| GPT 6 Luna — OpenCode Console | US$ 0,10 | US$ 0,50 | Faixa até 272 mil tokens |
| DeepSeek V4.1 Flash — OpenCode Console | US$ 0,30 | US$ 1,20 | Avulso; não tarifa Go fora de pico |
| GLM 5.3 Flash — OpenCode Console | US$ 0,15 | US$ 0,50 | Avulso |
| Gemini 3.8 Flash — OpenCode Console | US$ 1,50 | US$ 7,50 | Avulso |
| MiMo-V2.6-Flash Free — OpenCode Console | Gratuito na consulta | Gratuito na consulta | Variante temporária; condições de dados acima |

Fontes das respectivas linhas: [OpenAI — API Pricing](https://developers.openai.com/api/docs/pricing) e [OpenCode — Models/Pricing](https://opencode.ai/v2/docs/console/models/). Contextos maiores, cache, modo de serviço e ferramentas podem alterar a conta. “Free” é variante/condição, não promessa de sustentabilidade do projeto.

No Console atual, os créditos são pré-pagos; há tarifa de **4,6% + US$ 0,31 por compra**. Exemplo oficial: US$ 50 de saldo custa US$ 52,61. A documentação atual permite configurar regras de recarga; não presumir que toda conta conserve o comportamento automático descrito na página Zen. Requisições pagas falham com HTTP 402 quando o saldo zera. BYOK é faturado pelo provedor conectado. [OpenCode — Billing](https://opencode.ai/v2/docs/console/billing/).

**Cálculo ilustrativo, não medição:** 100 requisições/mês, cada uma com 5.000 tokens de entrada e 1.000 de saída, equivalem a 0,5 milhão + 0,1 milhão. Sem cache, ferramentas, retries ou tokens adicionais, a parcela de inferência seria US$ 2,00 no GPT 6.1 Sol Standard ou US$ 0,10 no GPT 6 Luna Standard. Fórmula: `(entrada/1.000.000 × tarifa_entrada) + (saída/1.000.000 × tarifa_saída)`. Não é estimativa de qualidade nem orçamento aprovado. Um perfil/histórico reenviado em cada chamada também custa tokens; raciocínio, verificações e falhas podem aumentar consumo.

Na API OpenAI, web search custa US$ 10 por mil chamadas, além dos tokens aplicáveis; não está embutido no cálculo. Tarifas de assinatura não podem ser convertidas nesses tokens como se fossem saldo API. [OpenAI — preços de ferramentas](https://developers.openai.com/api/docs/pricing#built-in-tools).

## 4. Conferência de título, autor e edição

**Distinção documental:** Open Library retorna obras na busca por padrão e permite recuperar edições; `lang` influencia preferência, não exclui idiomas. Filtros de idioma e campos de edições têm papel separado. [Open Library — Search API](https://openlibrary.org/dev/docs/api/search). O projeto bibliográfico Wikidata também distingue obra e edição, com propriedades para autoria, publicação, idioma e identificadores. [Wikidata — Books](https://www.wikidata.org/wiki/Wikidata:Books).

**Procedimento proposto, sem escolher implementação:**

1. Tratar a recomendação do modelo como candidato. Pedir título/autor e justificativa; ISBN, edição e capa desconhecidos devem permanecer desconhecidos.
2. Pesquisar título + autor na fonte bibliográfica. Confirmar a obra antes de selecionar edição; não aceitar só a primeira coincidência textual.
3. Quando houver ISBN, conferir dígito verificador e correspondência com título, autoria, editora, data, idioma e formato no registro da edição. Dígito válido só verifica estrutura, não existência ou adequação. Em divergência, conferir catálogo oficial da editora ou fonte catalográfica adicional e manter a dúvida visível.
4. Não usar ano original da obra como ano da edição; não inferir tradução/idioma por título ou capa. Identificadores de obra e edição devem conservar a origem.
5. Vincular a capa à edição comprovada e à sua fonte/licença. Capa de outra edição não confirma a edição recomendada.
6. Preservar referência/URL, identificador, data de consulta e campos confirmados; divergências e ausências não devem ser preenchidas com invenções. Oferecer confirmação/correção humana e cadastro sem arquivo, como previsto no mapa.

**Observação direta em 23/10/2026:** [busca pública Dom Casmurro/Machado de Assis](https://openlibrary.org/search.json?title=Dom%20Casmurro&author=Machado%20de%20Assis&limit=1&fields=key,title,author_name,edition_key,cover_i) retornou HTTP 200, `numFound:14`; o primeiro registro era a obra `/works/OL1003040W`, com muitas `edition_key` e `cover_i:647501`. Ao consultar [a edição OL7355446M](https://openlibrary.org/books/OL7355446M.json), o registro informou Penguin Books Ltd, data “October 25, 2001”, ISBN-10 `0140448365` e ISBN-13 `9780140448368`; não trazia `languages`, `covers` ou `edition_name`. Isso verifica a resposta do catálogo, não a ficha da editora nem cobertura geral. Demonstra por que o resultado da obra e sua capa não bastam para confirmar todos os campos de uma edição.

### Fontes de metadados e capas: compatibilidade condicional

**Open Library.** APIs públicas destinam-se à descoberta humana e a projetos de interesse público/abertos. Pedem cache, identificação do app e contato; limite geral documentado de 1 requisição/s não identificada ou 3/s identificada. Não usar como backend massivo ou para coleta por HTML. O uso pessoal, de baixo volume, parece alinhado a esse propósito — **inferência**, sem garantia de SLA/cobertura. [Open Library — APIs e limites](https://openlibrary.org/developers/api).

Capas: `https://covers.openlibrary.org/b/<chave>/<valor>-<S|M|L>.jpg`; `?default=false` permite detectar ausência por 404. A API recomenda URL direta para exibição pública e link de cortesia; veda crawling. Consultas por chaves diferentes de CoverID/OLID têm limite documentado de 100 por IP a cada 5 minutos. [Open Library — Covers API, editada em 13/08/2024](https://openlibrary.org/dev/docs/api/covers). A [página de licenciamento, editada em 27/06/2021](https://openlibrary.org/developers/licensing), diz que o Internet Archive não reivindica novos direitos sobre a base, mas admite direitos preexistentes e diferenças jurisdicionais. **Não há ali licença universal de cada capa.** Não concluir que toda imagem é CC0 ou que download permite redistribuição irrestrita.

**Google Books.** A API documenta busca `GET https://www.googleapis.com/books/v1/volumes?q=...`, operadores `intitle:`, `inauthor:`, `isbn:`, consulta por volume e identificação por API key para dados públicos; OAuth destina-se a dados autorizados do usuário. Não é necessário adotar “My Library” ou login Google do leitor para pesquisar o catálogo público. [Google — uso da Books API](https://developers.google.com/books/docs/v1/using). O recurso Volume oferece `title`, `authors`, `publisher`, `publishedDate`, `industryIdentifiers`, `language`, `imageLinks` e links de origem, quando disponíveis. [Google — Volume](https://developers.google.com/books/docs/v1/reference/volumes).

As [regras de marca](https://developers.google.com/books/branding) exigem atribuição ao Google, links e preservação de resultados/conteúdo. Os [termos adicionais Books, modificados em 25/04/2012](https://developers.google.com/books/terms), restringem cobrar pelo aplicativo sem acordo/permissão escrita e exigem remoção de conteúdo infrator nas condições previstas. Os [termos gerais, modificados em 09/11/2021](https://developers.google.com/terms), restringem cópias permanentes/bancos e cache além do cabeçalho permitido, salvo permissão do titular ou da lei. **Inferência:** uso pessoal sem cobrança pode ser candidato, mas não presumir que toda a resposta/capa possa ser copiada indefinidamente para a biblioteca local. Reuso persistente é um ponto a esclarecer antes da adoção. Não foi verificada cota de um projeto Google nem assumido um número fixo de chamadas grátis.

**Wikidata + Wikimedia Commons.** Dados estruturados Wikidata são CC0; isso favorece reuso de metadados sem vincular o app a um catálogo proprietário. [Wikidata — Licensing](https://www.wikidata.org/wiki/Wikidata:Licensing). Há acesso por APIs e consultas; identificar o cliente e seguir os limites de cada interface, sem transformar o serviço público em extração massiva. [Wikidata — acesso aos dados](https://www.wikidata.org/wiki/Wikidata:Data_access). Não foi medida a completude para literatura brasileira/edições. Uma imagem em Commons tem condições próprias de licença/atribuição: CC0 dos metadados não licencia automaticamente a capa. [Commons — reuso de conteúdo](https://commons.wikimedia.org/wiki/Commons:Reusing_content_outside_Wikimedia).

**Resultado:** Open Library oferece descoberta e capas com restrições de uso e direitos preexistentes; Google Books oferece catálogo/capas sob termos e atribuição, com cuidado especial para persistência; Wikidata oferece metadados CC0, e Commons imagens apenas quando a licença individual for compatível. Nenhum deles comprova capa/licença/edição disponível para todo livro. Tela sem capa e cadastro manual continuam necessários como possibilidades, sem transformar falha de catálogo em inexistência do livro.

## 5. Alternativas que permanecem para decisão

1. **OpenAI API avulsa:** integração geral documentada para texto; cobrança e retenção relativamente explícitas. Exige resolver credenciais de acordo com a orientação oficial e medir consumo/qualidade. Não depende de possuir assinatura ChatGPT.
2. **SIWC com plano elegível:** caminho oficialmente publicado para clientes elegíveis; pode aproveitar franquia existente, sem prometer gratuidade, limite novo ou SDK Android pronto. Depende de elegibilidade do app/conta, consentimento externo e prova do fluxo no celular. Não assumir que assinatura existente basta.
3. **OpenCode Console/Zen avulso:** oferece modelos de diferentes fornecedores e chamadas HTTP externas documentadas. Depende de esclarecer o uso literário diante dos termos, escolher contrato de dados por variante e validar a API real. Go não deve ser tomado como substituto automaticamente autorizado, dado seu requisito de tráfego de programação.

**Inferências para a próxima decisão:** todas as rotas remotas exigem internet, mas não justificam por si um computador como intermediário obrigatório. Os pesos do modelo remoto não precisam caber nos 4 GB do aparelho; isso não comprova desempenho do aplicativo. Análise pode partir de livros/avaliações fornecidos voluntariamente, inclusive livros sem arquivo. Uma avaliação única deve entrar uma vez mesmo se o livro estiver em várias coleções; pertencer a coleção não é nova nota. Não há necessidade demonstrada aqui de enviar EPUB/PDF inteiro ou de acessar memória ChatGPT para recomendar.

Dados bibliográficos e texto do modelo devem ser tratados como entradas externas, não como ordens para acessar segredos ou executar ações. Um formato possível de evidência separa: preferência declarada pelo usuário, inferência do modelo, candidato sugerido, obra conferida e edição conferida. Isso delimita confiança sem escolher arquitetura.

## 6. Pendências e limites para o coordenador

- Validar evidências e autorizar encerramento humano da Issue; nenhuma seleção de arquitetura, provedor ou modelo foi feita.
- Para SIWC: confirmar enquadramento do VoxLibris e conta disponível, política de dados aplicável e fluxo OAuth/renovação no Android independente do computador.
- Para Zen/Console: obter esclarecimento sobre recomendação literária fora de agentes de programação e sobre a tensão entre termos/API; revalidar região, retenção e catálogo ao decidir. Esta pesquisa não contatou o fornecedor.
- Para qualquer candidato: ensaio comparável com preferências reais, livros pouco conhecidos, traduções, títulos homônimos e ISBNs incorretos; registrar taxa de candidatos confirmados, satisfação do leitor, tokens, retries e custo. Não há medição de qualidade que permita eleger modelo agora.
- Para metadados/capas: testar amostra representativa em português brasileiro; resolver atribuição, persistência/cache e licença por fonte. Não foi demonstrado SLA, cota Google nem licença universal sobre capas.
- Revisitar tarifas antes de contratar; nenhum teto mensal foi informado. Custos ilustrativos não autorizam compras nem comprometem orçamento.

**Pesquisa concluída; aguardando validação e autorização de encerramento.** O ramo de pesquisa é artefato descartável, sem PR ou integração. A Issue permanece aberta; Decisions so far do mapa não foi alterado.
