# Fontes para o ensaio de confirmação bibliográfica

Consulta documental: **25/10/2026**. Apoio a [Validar confirmação bibliográfica automática no Android](https://github.com/rhlambertucci/voxlibris/issues/23), sem decisão definitiva de fonte ou encerramento. Premissa inicial recebida: o leitor autorizou experimentar **Open Library como fonte única**. Atualização recebida do coordenador: o ensaio real Android confirmou 1/5 e o leitor autorizou avaliar/testar **Wikidata como segunda fonte**. Esse resultado é informação recebida, não medição realizada por esta pesquisa. Não houve consulta aos cinco candidatos, chamada Google Books, inferência, cadastro, contato, compra ou acesso a credenciais. O ensaio real de Wikidata cabe ao Android.

Foi lida a seção 4 de `git show 2c2818a:docs/research/integracao-ia.md`. Suas observações de 23/10/2026 são evidência histórica, não resultados repetidos nesta pesquisa. A issue foi lida com `gh issue view`, sem alteração. Fontes abaixo são oficiais; data de consulta não implica data de atualização.

## Acesso, condições e identificação

**Fato documental — [APIs e diretrizes](https://openlibrary.org/developers/api), página editada em 09/10/2026:** APIs para descoberta humana, projetos abertos e de interesse público; recursos limitados. Pedem consultas úteis por iniciativa humana, cache e identificação por `User-Agent`/contato. Vedam coleta HTML, distribuição por múltiplos IPs, centenas de chamadas individuais e backend comercial de alto tráfego; infrações podem causar bloqueio. Extração massiva deve usar dumps.

**Fato documental:** a mesma página solicita registrar aplicativo/caso de uso por formulário; não descreve emissão de chave nem condiciona os endpoints de leitura à aprovação desse cadastro. Publica **1 requisição/s não identificada** e **3/s identificada**. Para uso frequente, pede nome do app e contato no `User-Agent`; o exemplo incorpora email no próprio cabeçalho. Não há evidência ali de cabeçalho `email` separado obrigatório.

**Inferência limitada:** o ensaio pequeno acionado pelo leitor parece compatível com a finalidade publicada. Cadastro solicitado, identificação e autenticação são coisas distintas; ausência de barreira técnica não elimina diretrizes. Não foi feito cadastro nem fornecido contato. Sem email real autorizado, não copiar endereço de exemplo nem prometer acesso à faixa identificada. `User-Agent: VoxLibris-Bibliographic-Prototype/0.1` pode nomear o app, mas, sem contato, deve permanecer no orçamento não identificado.

**Fato documental adicional — [Books / Work & Edition API](https://openlibrary.org/dev/docs/api/books), editada em 06/05/2025:** os exemplos de leitura são URLs públicas sem API key, bearer ou sessão. A [FAQ oficial](https://openlibrary.org/help/faq/about) distingue acesso aberto das funções que exigem conta, como empréstimos, edição do catálogo e personalização. Não confundir cadastro do aplicativo com conta do leitor ou com autorização para escrever no catálogo.

**Inferência técnica:** HTTP/JSON público permite implementar requisições HTTPS diretamente no Android, sem segredo embarcado nem servidor VoxLibris obrigatório. Isso não é certificação Android: conectividade, cabeçalhos, disponibilidade e comportamento no S24 FE/Android 16 ainda precisam do ensaio. Não há SLA demonstrado.

**Proposta para o protótipo, não regra oficial:** limitar globalmente Search/Work/Edition a no máximo uma chamada por segundo, serializar, usar cache e timeout, limitar tentativas e pausar diante de limitação. Simular falhas/limites com dublês identificados; não saturar o serviço para provar um erro. Os documentos consultados não estabelecem contrato universal de `Retry-After`, janela por dispositivo/IP ou código de erro para todas as rotas.

## Rotas e significado dos campos

**Fato documental — [Search API](https://openlibrary.org/dev/docs/api/search), editada em 07/05/2025:** busca retorna obras por padrão e mistura informação agregada de obra/edições. Aceita `title`, `author`, `q`, `fields`, `limit` e paginação. Campos comuns incluem `key`, `title`, `author_name`, `author_key`, `first_publish_year`, `edition_count` e `cover_i`; esquema não tem estabilidade garantida. `fields=*` é caro. `lang=pt` prefere português, sem excluir outros idiomas; filtro `language:por` tem função diferente.

O subobjeto `editions` contém correspondências de edição ordenadas por relevância; a documentação informa que apenas uma é exibida atualmente. Essa preferência também considera idioma, legibilidade e capa: primeira posição não comprova edição exata nem lista completa. [Search API](https://openlibrary.org/dev/docs/api/search).

**Fato documental — [Work & Edition](https://openlibrary.org/dev/docs/api/books):** obra agrupa edições semelhantes; edição possui informações específicas como editora/ISBN. Rotas documentadas (modelos de URL, não chamadas executadas aqui):

```text
GET https://openlibrary.org/search.json?title=<titulo-codificado>&author=<autor-codificado>&limit=<limite>&fields=key,title,author_name,author_key,first_publish_year,edition_count
GET https://openlibrary.org/works/<OLID-W>.json
GET https://openlibrary.org/works/<OLID-W>/editions.json
GET https://openlibrary.org/books/<OLID-M>.json
GET https://openlibrary.org/isbn/<ISBN>.json
```

O caminho ISBN é uma alternativa para chegar à edição. Preferir esses contratos ao `/api/books`, apresentado como legado na mesma página. A rota por obra permite buscar suas edições; esta pesquisa não verificou parâmetros de paginação dessa rota.

**Fato documental — [tipo obra](https://openlibrary.org/type/work):** `title`, `subtitle`, `authors` (papéis/referências), `translated_titles`, `other_titles`, `description`, `original_languages`, `first_publish_date`, `cover_edition`, `covers` e assuntos. A definição disponível foi editada em 09/08/2010; é referência de estrutura, não garantia de preenchimento atual de todos os registros.

**Fato documental — [tipo edição](https://openlibrary.org/type/edition), editada em 25/02/2021:** `title`, `subtitle`, `authors`, `by_statement`, `publish_date` (string), `edition_name`, `languages`, `publishers`, `publish_places`, `isbn_10`, `isbn_13`, `physical_format`, `number_of_pages`, `pagination`, `works`, `source_records`, `translation_of` e `translated_from`. Campos podem ser listas/referências e datas não são necessariamente ISO. Ver também [atribuição de campos a obra/edição](https://openlibrary.org/about/work_edition).

**Implicações propostas para a evidência:** guardar origem Open Library, URL/OLID de obra e edição separadamente, instante de consulta, título/autoria recebidos e campos que sustentaram a correspondência. Nomes em Search e referências de autoria em Work/Edition não têm formato idêntico. Não promover `first_publish_year`, ISBNs agregados ou `cover_i` da busca a prova de uma edição. Título traduzido/homônimo requer evidência adicional, não apenas semelhança textual. Campo ausente permanece desconhecido; falha, ambiguidade ou ausência de resultado não provam inexistência. Confirmação bibliográfica não valida a sinopse gerada nem ausência de spoilers. Essas são regras propostas de interpretação para a issue, não garantias do catálogo.

## Metadados, direitos e termos

**Fato documental com limitação de acesso — [licenciamento Open Library](https://openlibrary.org/developers/licensing):** o resultado indexado atual do domínio oficial reproduziu o texto segundo o qual o Internet Archive não reivindica novos direitos autorais/proprietários sobre o material da base, ressalvando direitos preexistentes e diferenças jurisdicionais. A abertura direta retornou timeout, inclusive após alternativa de URL; não foi possível revalidar a revisão integral da página. A pesquisa anterior registrava edição de 27/06/2021; essa data não foi confirmada novamente.

**Limite:** isso não equivale a licença CC0 universal, liberação de todo conteúdo descritivo ou licença de cada capa. Cache é solicitado nas diretrizes da API, mas não elimina direitos de terceiros. Esta pesquisa não dá garantia jurídica nem autoriza redistribuição irrestrita de capas/textos.

**Fato sobre a referência aplicável:** o rodapé Open Library e a FAQ apontam os [Termos de Uso do Internet Archive](https://archive.org/about/terms). O [Help Center oficial](https://archivesupport.zendesk.com/hc/en-us/articles/360014755952-Archive-org-Information) também remete a esse conjunto de termos, privacidade e copyright.

**Limite material:** `/about/terms.php` redirecionou para `/about/terms`, cujo leitor web retornou “Javascript is required”. O preview abriu a URL, mas duas snapshots falharam com `Preview automation snapshot timed out after 15000ms.`; leitura do corpo devolveu vazio. O navegador alternativo estava indisponível (`Browser is not available: iab`, inventário sem navegadores). Alternativas oficiais de URL não recuperaram o texto completo. Não foi usada cópia de terceiros nem versão histórica como se fosse política vigente. Portanto não há validação integral atual dos termos/política nesta nota.

## Destinatário e privacidade das consultas

**Fato documental:** Open Library é operada pelo Internet Archive, conforme a [FAQ](https://openlibrary.org/help/faq/about). Para as rotas acima, o destinatário é `openlibrary.org` / Internet Archive. O conjunto de políticas oficialmente referenciado está em [Terms / Privacy / Copyright](https://archive.org/about/terms), com a limitação de leitura já descrita.

**Fato documental — [blog oficial do Internet Archive](https://blog.archive.org/2016/11/29/help-us-keep-the-archive-free-accessible-and-private/):** correção adicionada em 2021 esclarece que podem coletar IP em logs principais ao diagnosticar ataques ou erros, e que outros sistemas também podem coletá-lo. Isso invalida prometer que o serviço nunca registra IP.

**Fato documental, escopo restrito — [What is a view?](https://archivesupport.zendesk.com/hc/en-us/articles/360018536672-What-is-a-view):** a ajuda sobre contagem de visualizações do Archive descreve processamento diário de logs, identificador derivado de IP com chave diária, geolocalização aproximada e exclusão de chaves antigas. Diz que, na maioria das circunstâncias, os servidores não registram IP bruto. Isso não documenta individualmente Search/Work/Edition nem prazo de eliminação de todos os logs; exclusão da chave diária não é sinônimo de exclusão dos registros.

**Inferência técnica delimitada:** uma chamada direta entrega os termos consultados, caminho/identificador, cabeçalhos e IP de saída da conexão à infraestrutura destinatária. Só título/autoria e ISBN pertinente devem compor a consulta; não anexar perfil, notas, histórico, justificativa pessoal, arquivos ou trechos. Nome do app no cabeçalho e eventual contato também são dados transmitidos. HTTPS protege o transporte, sem ocultar a requisição do destinatário. Não se conclui anonimato por faltar login/perfil.

**Não documentado/verificado aqui:** retenção precisa de consultas Search/Work/Edition, lista integral de campos de log, tratamento de cada camada de infraestrutura, prazo de retenção de IP de diagnóstico, associação entre chamadas, acesso interno e exceções completas de compartilhamento. A política integral ficou inacessível; as fontes auxiliares não substituem sua leitura nem sustentam promessa de retenção zero. A localização das coleções citada na ajuda geral não certifica região de processamento da API.

## Comparação limitada com Google Books

**Fato documental revalidado — [Google Books: Using the API](https://developers.google.com/books/docs/v1/using):** requisições devem identificar o projeto por API key para dados públicos ou usar token OAuth 2.0 para acesso autorizado. Pesquisa de catálogo público não implica login Google do leitor; dados privados/personalização exigem autorização apropriada. Isso é diferente dos exemplos públicos sem chave da Open Library. Nenhuma chave foi obtida, projeto criado ou chamada à API Google realizada. Não foram comparadas cobertura, cotas ou qualidade neste trabalho.

## O que permanece para o ensaio e decisão humana

O Android deve produzir evidência real dos candidatos e testar homônimos, divergências, traduções, inexistente, ambiguidade, rede e limite com dublês quando necessário. Medir cobertura, suficiência e independência do computador; a documentação não comprova esses resultados. Contato real, cadastro e interpretação integral dos termos continuam sem execução/validação nesta pesquisa. O leitor mantém a decisão sobre suficiência da fonte e aprovação do protótipo; a issue permanece sob seu controle.

## Complemento: Wikidata como segunda fonte autorizada para avaliação

### Leitura pública e parâmetros

**Fato documental:** a [Wikibase API](https://www.mediawiki.org/wiki/Wikibase/API) integra a MediaWiki Action API e publica leitura em `https://www.wikidata.org/w/api.php`. As ajudas de [wbsearchentities](https://www.wikidata.org/wiki/Special:ApiHelp/wbsearchentities) e [wbgetentities](https://www.wikidata.org/wiki/Special:ApiHelp/wbgetentities) exigem direitos de leitura, sem exigir token de escrita, API key ou login para esses módulos públicos. A documentação de [limites atuais](https://www.mediawiki.org/wiki/Wikimedia_APIs/Rate_limits) contempla explicitamente clientes não autenticados. Não há cadastro/chave necessários para este fluxo de leitura; autenticação para outros usos não foi avaliada.

Modelos de requisição para o ensaio; **não executados com candidatos nesta pesquisa**. Codificar os valores de consulta e as barras verticais quando necessário:

```text
GET https://www.wikidata.org/w/api.php?action=wbsearchentities&search=<titulo>&language=pt&uselang=pt&type=item&limit=5&format=json&maxlag=5
GET https://www.wikidata.org/w/api.php?action=wbgetentities&ids=<QID1>|<QID2>&props=labels|aliases|claims&languages=pt|en&format=json&maxlag=5
```

**Fato documental — [wbsearchentities](https://www.wikidata.org/wiki/Special:ApiHelp/wbsearchentities):** pesquisa rótulos e aliases. `language=pt` orienta seleção, enquanto `uselang=pt` orienta apresentação; há fallback linguístico, desativável com `strictlanguage`. `limit=5` é válido (intervalo documentado 0–50), mas é teto de resultados, não cinco confirmações. A busca textual não é um filtro bibliográfico de autoria.

**Fato documental — [wbgetentities](https://www.wikidata.org/wiki/Special:ApiHelp/wbgetentities):** permite `props=labels|aliases|claims`, `languages=pt|en` e até 50 IDs na faixa comum; resolve redirects por padrão. `languages` filtra valores internacionalizados, não comprova idioma da edição nem traduz títulos. `languagefallback` é opção separada. **Limite de interpretação:** não presumir que `languages=pt|en` remova declarações cujo valor textual esteja em outro idioma. Referências a autores em claims não vêm automaticamente expandidas em seus nomes; seus QIDs podem demandar outra leitura pública agrupada.

**Inferência técnica:** esse contrato HTTPS/JSON permite tentar leitura direta Android sem segredo ou servidor VoxLibris obrigatório. A documentação não comprova conectividade, latência ou suficiência bibliográfica no celular; esses resultados ainda pertencem ao ensaio autorizado.

### Título, autoria e obra versus edição

**Fatos documentais:**

- [P50 — author](https://www.wikidata.org/wiki/Property:P50): criador principal de obra escrita, valor do tipo item. O QID identifica a entidade autor; não é nome livre nem identidade resolvida apenas por igualdade de rótulo.
- [P1476 — title](https://www.wikidata.org/wiki/Property:P1476): título como texto monolíngue, com valor e idioma. É distinto do rótulo/alias da entidade.
- [P31 — instance of](https://www.wikidata.org/wiki/Property:P31): tipo/classe da entidade. Deve ajudar a distinguir obra literária de filme, pessoa ou edição; classes/subclasses variadas impedem tratar um único QID de classe como definição universal de livro.
- [P629 — version, edition or translation of](https://www.wikidata.org/wiki/Property:P629): aponta da versão/edição/tradução para a entidade correspondente de origem. Não é prova isolada de idioma ou de ISBN.

O [WikiProject Books](https://www.wikidata.org/wiki/Wikidata:WikiProject_Books) modela obra e edição separadamente. Edições têm itens próprios e podem trazer P629, título específico, tradutor, editora, data, idioma e ISBN; reimpressão idêntica pode compartilhar item. **Proposta de leitura:** conferir rótulos/aliases/P1476, P50 e P31; quando houver P629, registrar separadamente a entidade da edição e a obra ligada. Não transferir automaticamente ISBN, páginas ou idioma entre elas. Conservar QID/URL, instante e declarações/referências que sustentaram a correspondência. Claims podem faltar, divergir ou não ter referências; primeira posição, alias ou rótulo sozinho não confirmam título/autoria. Ausência de P50/P629 não prova inexistência. Nenhuma dessas regras foi validada contra os candidatos aqui.

### Identificação, limites e maxlag

**Fato documental:** a [política de User-Agent](https://foundation.wikimedia.org/wiki/Policy:User-Agent_policy) exige cabeçalho identificável e contato; clientes genéricos ou sem identificação podem ser bloqueados. Uma URL completa é alternativa documentada ao email. **Proposta sem inventar contato:** `User-Agent: VoxLibris-Bibliographic-Prototype/0.1 (https://github.com/rhlambertucci/voxlibris)`. É a URL real do projeto; sua aceitação efetiva não foi ensaiada. Não é credencial nem cria cadastro, e não exige usar telefone.

**Fato documental — [limites Wikimedia](https://www.mediawiki.org/wiki/Wikimedia_APIs/Rate_limits), editados em 15/10/2026:** política nova em 2026, sujeita a experimentação/mudança. Tabela atual: 10 requisições/min para não identificados além do IP; 200/min para automação não autenticada com UA conforme a política. Recomenda no máximo três requisições concorrentes e respeitar `Retry-After` em HTTP 429; HTTP 503 também pode indicar sobrecarga. Sem cabeçalho de espera, orienta pelo menos cinco segundos ou backoff exponencial. Esses números não são SLA nem cota garantida do protótipo, e não são os limites específicos do serviço SPARQL.

**Fato documental — [maxlag](https://www.mediawiki.org/wiki/Manual:Maxlag_parameter):** parâmetro opcional recomendado; o manual sugere `maxlag=5` e pausa de pelo menos cinco segundos diante do erro, respeitando `Retry-After`. Pode retornar JSON `error.code=maxlag` com **HTTP 200**; sucesso HTTP não basta. Tarefas interativas podem omiti-lo; tarefas não interativas devem usá-lo, conforme o manual e a [etiqueta da API](https://www.mediawiki.org/wiki/API:Etiquette). **Proposta:** mantê-lo no ensaio, serializar chamadas, agrupar QIDs, cachear e limitar retries; simular falhas sem esgotar limites reais. Não tratar `maxlag` como timeout ou autorização para elevar tráfego.

### Licença e privacidade Wikimedia

**Fato documental — [Wikidata:Licensing](https://www.wikidata.org/wiki/Wikidata:Licensing):** dados estruturados nos namespaces principal, Property, Lexeme e EntitySchema são disponibilizados sob CC0. Texto nos outros namespaces tem CC BY-SA 4.0. Isso favorece reutilizar os metadados estruturados recebidos; não estende CC0 a imagens/capas, páginas externas ou textos integrais referenciados. Licença não garante correção das declarações nem resolve todos os direitos de terceiros.

**Fato documental — [política de privacidade Wikimedia](https://foundation.wikimedia.org/wiki/Policy:Privacy_policy):** destinatário desta rota é `www.wikidata.org`, serviço Wikimedia operado pela Wikimedia Foundation. A política cobre os sites Wikimedia e informa recebimento automático de IP do dispositivo/proxy, requisições/páginas e horários, além de informações técnicas conforme o cliente. IP pode permitir inferir localização. Confidencialidade tem exceções, incluindo processo legal válido, proteção de pessoas/infraestrutura, prestadores e pesquisa nas condições descritas. Em geral, dados pessoais são apagados, agregados ou desidentificados após 90 dias; dados não pessoais podem permanecer. Isso não promete anonimato ou exclusão de todo dado em 90 dias.

**Fato documental — [diretrizes de retenção](https://foundation.wikimedia.org/wiki/Legal:Data_retention_guidelines), editadas em 20/02/2026:** tabela prevê até 90 dias para apagar/agregar/desidentificar IPs operacionais, UA identificável e logs de termos de busca. Há exceções: backups até cinco anos; extensão eventual da tabela `wmf.webrequest` para 180 dias por investigação de picos automatizados; retenção razoavelmente necessária para segurança, abuso e questões legais. Dados agregados podem persistir. Não atribuir automaticamente cada exceção a cada requisição deste protótipo, nem equiparar agregação a apagamento integral. A documentação não especifica aqui o percurso e prazo efetivo de cada chamada `wbsearchentities`/`wbgetentities` em todas as camadas.

**Inferência técnica e limite do ensaio:** consultas entregam texto pesquisado/QIDs, cabeçalhos e IP de saída à infraestrutura Wikimedia, mesmo sem conta. Enviar apenas dados bibliográficos necessários; não perfil, histórico, notas ou justificativa pessoal. Nenhuma consulta a candidato, cadastro ou decisão de adoção foi feita nesta complementação. O ensaio Android e o parecer humano determinarão a suficiência da segunda fonte.
