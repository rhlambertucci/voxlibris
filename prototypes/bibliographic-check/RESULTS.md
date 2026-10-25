# Confirmação bibliográfica automática no S24 FE

Data: **25/10/2026**. Pergunta: [Validar confirmação bibliográfica automática no Android](https://github.com/rhlambertucci/voxlibris/issues/23).

**Estado: experimento aprovado pelo leitor em 25/10/2026; combinação aceita com os limites documentados e encerramento da issue autorizado.**

## Resultado observado e proposta

Consultas automáticas diretamente no Samsung S24 FE (`SM-S721B`, Android 16) confirmaram **1 de 5 candidatos pela Open Library** e **2 de 5 pelo Wikidata**, com correspondências complementares: **3 de 5 na combinação**. Os outros dois foram omitidos. O controle inventado não foi confirmado em nenhuma fonte. Não houve inferência, novo login, chave, compra, cadastro ou envio de perfil/arquivo.

**Proposta para decisão humana:** considerar Open Library com Wikidata como combinação suficiente para a primeira versão **se o leitor aceitar essa cobertura limitada e listas menores, inclusive vazias**. Conservar a fonte/identificador e o instante da conferência, separando obra de edição e bibliografia de sinopse. A alternativa é considerar a cobertura insuficiente e deliberar sobre outra fonte ou estratégia; o experimento não autoriza cadastro, gastos ou adoção automática de Google Books.

Não há taxa de acerto universal demonstrada: são cinco candidatos conhecidos, de uma resposta fictícia anterior. Confirmação em catálogo colaborativo é evidência identificável de correspondência, não garantia editorial de existência, identidade perfeita ou metadados infalíveis.

## Autorizações e isolamento

O leitor autorizou: **“Sim, testar Open Library primeiro”**. Após a cobertura de 1/5 ser informada, autorizou: **“Sim, avaliar e testar Wikidata”**. A escolha definitiva foi reservada ao parecer após o ensaio.

- Pacote novo: `org.voxlibris.bibliographylab`. Sem acesso às credenciais/guardas das bancadas anteriores; não foi copiado código de autenticação.
- Checkout e branch isolados `prototype/confirmacao-bibliografica`, base `e5b02a654b8f3798e4ee1902696abc2400cd1712` da bancada anterior. Sem produção, PR ou merge.
- Candidatos, apresentações e justificativas copiados da [resposta do experimento anterior](../recommendation-quality/RESPONSE.md), sem nova geração. A igualdade textual das cinco apresentações e justificativas foi conferida.
- As ressalvas de conteúdo da resposta antiga foram preservadas como citação histórica do modelo. **Não são filtros ativos**. Nenhuma obra foi omitida por tema, violência ou terror; os dois descartes são exclusivamente bibliográficos.

## Consultas reais e evidências

Todos os 14 pedidos retornaram HTTP 200. Seis Open Library, seis buscas Wikidata e duas consultas agrupadas de detalhes/autores. Os horários entre inícios respeitaram pelo menos 1.250 ms. Sem retry, scraping, chamada de inferência ou exaustão de cota. Nenhum ISBN foi enviado: não era necessário à estratégia ensaiada.

- Open Library: entre `2026-10-25T13:11:39.060Z` e `13:11:46.074Z` (aproximadamente 7,0 segundos de lote). Tempos individuais registrados: 295–1.691 ms.
- Wikidata: entre `2026-10-25T13:16:27.658Z` e `13:16:37.518Z` (aproximadamente 9,9 segundos de lote). Tempos individuais: 280–1.106 ms.
- São observações desta conexão e desta rodada; não latências garantidas do produto.
- Fonte primária da coleta: [requests.json](requests.json) e [wikidata-requests.json](wikidata-requests.json). Contêm URL completa, hora do início, HTTP, duração e corpo JSON recebido, além de modelo/versão Android. Não contêm IP local do leitor nem credenciais; isso não impede o destinatário de receber dados de conexão.
- Decisões: [evaluation.json](evaluation.json), [wikidata-evaluation.json](wikidata-evaluation.json). A segunda evidência foi compactada no computador para remover corpos repetidos e claims alheios à correspondência; nenhum resultado foi alterado. O registro integral original foi preservado no log HTTP. A versão compacta foi devolvida ao pacote próprio para permitir reabrir os resultados sem chamadas adicionais.
- Invólucro nativo: `HttpURLConnection`, HTTPS direto. O computador instalou e conduziu o ensaio por ADB e copiou evidências; **não serviu de proxy nem de intermediário para consultas**, e o aplicativo não depende de um servidor VoxLibris. Não foi feito ensaio adicional com o cabo removido.

| Candidato | Open Library | Wikidata | Decisão combinada |
| --- | --- | --- | --- |
| Um corpo na biblioteca — Agatha Christie | Nenhum resultado | Obra literária [Q741407](https://www.wikidata.org/wiki/Q741407), autoria P50 [Q35064](https://www.wikidata.org/wiki/Q35064) | Confirmada |
| Morte na Mesopotâmia — Agatha Christie | Nenhum resultado | Nenhum resultado para o título consultado | Omitida: evidência insuficiente |
| O clube do crime das quintas-feiras — Richard Osman | Nenhum resultado | Obra literária [Q104881034](https://www.wikidata.org/wiki/Q104881034), autoria P50 [Q7328202](https://www.wikidata.org/wiki/Q7328202) | Confirmada |
| A vida invisível de Eurídice Gusmão — Martha Batalha | Nenhum resultado | [Q64166529](https://www.wikidata.org/wiki/Q64166529), adaptação cinematográfica | Omitida: filme não confirma a obra literária |
| A máquina do tempo — H. G. Wells | [OL26415828W](https://openlibrary.org/works/OL26415828W), título “A Maquina do Tempo” e autoria coincidentes | Resultados incluíram filmes, uma edição e obra com título/rótulos insuficientes nos dados selecionados | Confirmada pela Open Library |

Open Library retornou também a obra `OL26415437W`, cujo título acrescenta “Edicao comentada - Classicos Zahar”. Esse resultado não foi igualado automaticamente ao candidato. O resultado simples `OL26415828W` satisfez a regra. Isso não resolve possíveis duplicatas do catálogo global.

No Wikidata, a busca de A máquina do tempo incluiu a obra `Q627333`, mas o detalhamento filtrado para rótulos/aliases pt/en não continha correspondência exata ao título português; o texto de busca fazia referência a outro idioma. A regra conservadora não usou só a descrição do resultado para forçar a correspondência. Isso não é ausência da obra no Wikidata.

Controle negativo: **O farol de papel de Zzqxv 23 — Autora Fictícia Zzqxv**, inventado exclusivamente para o ensaio, retornou zero resultados nas duas fontes. Não é uma sexta recomendação nem prova universal de detecção de invenções.

## Regra exercitada

1. Tratar a recomendação do modelo como candidato, não como prova.
2. Open Library: comparar título da obra ou título de edição explicitamente vinculada, juntamente com autoria no mesmo registro. Preservar OLID e campos usados. Mais de uma obra exata no conjunto retornado fica ambígua.
3. Wikidata: conferir título em rótulos/aliases/P1476, tipo literário explícito P31 e autor P50, resolvendo o nome do autor por seu QID. Não promover item com P629 a obra; nem filme a livro. Preservar QID da obra e do autor.
4. Normalizar caixa, acentos, espaços e pontuação; não fazer tradução automática, aceitar só sobrenome, aproximação ampla ou título apenas parecido. Essa regra pode perder correspondências legítimas.
5. Incluir somente candidatos com evidência suficiente. Não preencher vagas com novos candidatos nem fabricar confirmação. A lista combinada preservou ordem e categorias originais: duas sugestões próximas e uma de ampliação.

Não há identificação biográfica exaustiva de autores homônimos: a conferência de nomes com identificadores é suficiente apenas dentro da amostra avaliada. Os tetos de dez resultados Open Library e cinco Wikidata não tornam a busca exaustiva. A whitelist de tipos literários é conservadora e não percorre todas as subclasses. Claims/rótulos colaborativos podem faltar ou estar errados; aliases e traduções exigem cautela.

## Obra, edição e conteúdo

Nenhuma edição foi selecionada automaticamente. **Idioma, ISBN, tradutor e paginação permanecem não confirmados** no resultado. O protótipo não reutiliza ISBN agregado, ano da obra ou páginas de outra edição. `lang=pt` da Open Library e `languages=pt|en` do Wikidata não comprovam idioma do exemplar.

As três recomendações mantêm título, autoria, apresentação sem spoilers e justificativa originais. A interface identifica esses textos como **do modelo anterior**, separados da fonte bibliográfica. A consulta de existência não verifica sua fidelidade, adequação ao perfil, ausência de spoilers ou aprovação editorial. Não foram solicitadas sinopses nem capas aos catálogos.

## Situações simuladas percorridas no Android

Os dez percursos foram executados no APK pelo mesmo módulo de correspondência da interface, usando a entrada restrita de cenário descrita no README. Registros em [evidence/](evidence/), `scenario-0.json` a `scenario-9.json`. São **dublês**, sem chamadas externas, não falhas provocadas no serviço real nem testes de infraestrutura da Wikimedia/Open Library.

| Situação | Resultado observado |
| --- | --- |
| Correspondência | Uma recomendação; edição continua desconhecida |
| Homônimo / autoria divergente | Zero; título igual com outro autor rejeitado |
| Ambiguidade | Zero; duas obras exatas não resolvidas pelo primeiro resultado |
| Tradução explicitamente vinculada | Obra aceita pelo título da edição ligada, sem inferir idioma ou ISBN |
| Apenas título original diferente | Zero; tradução não inventada |
| Edição diferente | Obra aceita, mas ISBN/idioma/páginas da outra edição não aparecem como confirmados |
| Lista menor | Uma de duas; vaga não preenchida |
| Nenhum resultado | Zero, com explicação de falta de confirmação |
| Rede indisponível | Zero, estado indisponível e sem tentativa automática |
| Limite de consultas | Zero, HTTP 429 e espera de 60 segundos explicitamente simulados |

O transporte nativo serializa e interrompe o lote após falha HTTP/conexão; no Wikidata também reconhece `body.error` mesmo com HTTP 200 (como `maxlag`). Não ocorreu 429, maxlag ou perda de rede real nesta rodada; os percursos exercitam a interpretação de resposta/falha com dublês, não a pilha de rede em cada condição. Ao reabrir o aplicativo, as evidências anteriores foram restauradas sem repetir os lotes.

## Condições e privacidade

[SOURCES.md](SOURCES.md) reúne as fontes oficiais atuais e limitações de leitura documental.

- **Open Library / Internet Archive**: leitura pública documentada sem chave; finalidade de descoberta humana, cache e identificação solicitados. Faixa padrão 1 consulta/s, adotada com margem no ensaio; não foi reivindicada a faixa de 3/s com email. UA identifica a bancada e a URL do projeto, sem contato pessoal inventado. Cadastro do caso de uso é solicitado, mas não foi feito nem confundido com autenticação obrigatória. Uso pessoal de baixo volume parece compatível com a finalidade publicada — inferência limitada, sem SLA. Termos/política completos não puderam ser recuperados integralmente; o relatório não promete retenção zero, anonimato ou licença universal dos metadados. A fonte operacional escolhida e essa limitação precisam do parecer do leitor.
- **Wikidata / Wikimedia Foundation**: leitura pública sem chave/cadastro, dados estruturados CC0. UA identifica app/URL; consultas serializadas, agrupamento de QIDs, cache, maxlag=5 e nenhum retry. A política Wikimedia prevê dados técnicos e de uso, incluindo IP, e retenção/desidentificação com exceções descritas nas fontes; não é anonimato nem exclusão garantida de todo dado em 90 dias.
- Enviados somente títulos/autorias à Open Library e títulos/QIDs ao Wikidata, junto aos cabeçalhos/dados de conexão. Sem perfil, notas, justificativas pessoais, histórico, EPUB/PDF, trechos ou credenciais. A ausência de perfil/login **não torna consultas anônimas**.
- Nenhuma conta, custo ou serviço pago foi autorizado/adotado. Google Books não foi consultado; sua documentação exige chave/OAuth. Sem licença presumida para capas ou reprodução de textos externos.

## Verificação e artefatos

Compilação e verificação de assinatura Android passaram. Avisos: Java source/target 8 e método WebView de navegação obsoleto na bancada, sem impedir execução. APK final `0.1-bibliography`, SHA-256 `0F4BAEDD61179253C286F2002469A45200011A77D2ED06112934778AF4BA4616`.

O APK foi reinstalado preservando os registros; as consultas originais não foram repetidas após os ajustes de apresentação/compactação. A versão final pede menos campos de autores e inclui `info`; esses pedidos otimizados não foram repetidos no serviço. A evidência da rodada usa os URLs originais documentados nos logs. Não há pretensão de provar o desempenho de uma implementação final de produção.

Revisão visual da bancada no S24 FE e da página offline, percursos de lista menor/vazia e conferência do estado em cada cenário realizados. Capturas: [resultado real](evidence/real.png), [limite simulado](evidence/limit.png). A página mantém botões de toque, abas acessíveis por teclado, fonte legível e quebras de texto sem rolagem horizontal na inspeção web; não substitui auditoria de acessibilidade do produto final. Nenhuma suíte de testes adicionada ao protótipo descartável.

Texto/JSON relidos como UTF-8; igualdade das apresentações e justificativas com a resposta anterior conferida. Código, evidências e revisão autocontida ficam apenas nesta branch descartável.

## Parecer humano e aceite final

Após receber o relatório e a apresentação dos resultados, o leitor respondeu **“Aprovo”** à pergunta: “Você aprova Open Library + Wikidata para a primeira versão, aceitando esses limites e listas menores ou vazias, e autoriza encerrar Validar confirmação bibliográfica automática no Android?”

Ficam aceitos Open Library + Wikidata como combinação inicial e o comportamento de omitir candidatos sem confirmação suficiente, inclusive retornando lista vazia. A cobertura observada de três entre cinco candidatos foi considerada suficiente para esta etapa. Permanecem os limites sobre edição, sinopse, catálogos colaborativos, privacidade e condições documentais descritos neste relatório. Nenhuma nova consulta, inferência, conta, gasto ou alteração de produção foi autorizada por esse aceite.

Encerramento autorizado somente para esta decisão; a consolidação dos critérios da primeira versão e o mapa seguem seus próprios estados e aprovações.
