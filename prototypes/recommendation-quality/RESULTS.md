# Qualidade das recomendações com perfil fictício — resultado parcial

Data do experimento: 25/10/2026.
Ticket: [Validar qualidade das recomendações com perfil fictício](https://github.com/rhlambertucci/voxlibris/issues/22).
Estado: ensaio concluído; verificação bibliográfica realizada; utilidade e pertinência confirmadas pelo leitor. Critério mínimo de conteúdo registrado. Aceite final e encerramento autorizados pelo leitor em 25/10/2026.

## Pergunta e alcance

Uma única lista gerada com GPT-6-Luna na rota SIWC demonstrada no S24 FE atende ao perfil fictício e permite confirmar as obras? Este experimento não testa repetibilidade, personalização real, geração automática de fontes ou política de dados reais.

## Autorizações e execução

O leitor respondeu “Sim” ao pedido que reunia instalação, login, exatamente uma inferência com o texto integral de REQUEST.txt e consumo da franquia, confirmando créditos para apps desativados. Após autorizar depuração USB, conduziu pessoalmente login e autorização no navegador e confirmou retorno ao aplicativo. Não houve inspeção do navegador de autenticação ou coleta de credenciais.

- Samsung S24 FE, modelo SM-S721B, aparelho já validado com Android 16 no ensaio anterior; nenhuma ampliação de suporte.
- Novo pacote org.voxlibris.recommendationlab, sem substituir o ensaio anterior, sem copiar seu cofre nem apagar sua guarda.
- Catálogo autenticado consultado; GPT-6-Luna escolhido explicitamente. Slug retornado: gpt-6-luna.
- Diálogo conferido com modelo e pedido completos; uma única ativação de “Enviar uma vez”.
- response.completed recebido; contador visível: 1 pedido.
- Consumo informado: 420 tokens de entrada e 1.530 de saída. Isso não é valor financeiro nem garantia de franquia disponível.
- store:false e stream:true; nenhum anexo, arquivo do livro, trecho ou dado pessoal real de leitura enviado. O login usa a conta real e isso não implica anonimato.
- Sem retry, segundo pedido, troca de modelo ou fallback pago.
- Saída realizada: protótipo exibiu “Revogação confirmada; tokens locais apagados. Registro conservado.” Contador permaneceu em 1. Não foi coletado o cofre.
- Sem auditoria de fatura/percentual semanal. Créditos desativados têm como evidência a confirmação do leitor.

## Artefatos reproduzíveis

- REQUEST.txt: texto exato autorizado e incorporado no APK; igualdade conferida localmente.
- RESPONSE.md: resposta bruta do modelo, sem correções editoriais.
- result.json: pedido, modelo, resposta, evento final e nota de consumo, sem credenciais.
- RealActivity.java, AndroidManifest.xml, res/xml e build.ps1: bancada descartável.
- Base: 3d928cb31215a4396a0f6be9ea8c28712d52a5b5; branch prototype/recommendation-quality. Sem PR ou merge.
- APK versão 0.1-fictional-profile, SHA-256 091E760089D8F0CA549307A1B96A547DC772D58A273FF5A69DDAFCD3C5448DED.
- Compilação e verificação de assinatura passaram, com aviso Java source/target 8 e API obsoleta da bancada. APK e build ficam ignorados pelo Git; reconstrução pelo build.ps1.
- A bancada herdou os rótulos “pedido sintético” e “Resposta sintética” no painel de estado; neste ensaio eles identificam o pedido de recomendações fictícias, não a antiga frase de teste. O pedido real é o registrado integralmente em result.json.
- Arquivo de resultado lido somente do diretório externo da bancada; não foram lidos arquivos de credenciais.

## Resultado e confirmação bibliográfica

Consulta em 25/10/2026. Cinco títulos/autorias confirmados; nenhuma obra inexistente detectada nesta amostra. A verificação foi feita pelo agente após a geração, não pelo modelo nem por uma implementação de produção. ISBNs e paginações abaixo são da verificação externa, não informação gerada pelo modelo.

1. **Um corpo na biblioteca — Agatha Christie.** Sugestão próxima: investigação clássica com Miss Marple. [L&PM](https://www.lpm.com.br/site/default.asp?ID=945092&Template=../livros/layout_produto.asp) confirma título, autoria, tradução de Petrucia Finkler, ISBN 9788525431295 e 224 páginas. Edição brasileira identificada.
2. **Morte na Mesopotâmia — Agatha Christie.** Sugestão próxima: investigação em expedição arqueológica. [Catálogo L&PM 2014, p. impressa 88](https://www.lpm.com.br/downloads/arquivos/CatalogoPocket2014.pdf) confirma título, autoria, tradução de Henrique Guerra, ISBN 9788525421616 e 272 páginas. [Catálogo HarperCollins Brasil](https://harpercollins.com.br/collections/livros-de-harpercollins-57045) corrobora título/autoria e edição brasileira. A página individual retornou campos de template, portanto seus detalhes não foram tratados como ficha técnica validada.
3. **O clube do crime das quintas-feiras — Richard Osman.** Sugestão próxima: mistério de grupo e personagens. [Intrínseca](https://loja.intrinseca.com.br/o-clube-do-crime-das-quintas-feiras/) confirma título, autoria, tradução de Jaime Biaggio, ISBN 9786555601787 e 400 páginas. A ressalva do modelo sobre possível extensão acima de 400 não se aplica a esta edição identificada; não foi afirmada uma paginação exata falsa.
4. **A vida invisível de Eurídice Gusmão — Martha Batalha.** Ampliação para ficção brasileira e ambientação no Rio dos anos 1940. [Companhia das Letras](https://www.companhiadasletras.com.br/9788535927061-a-vida-invisivel-de-euridice-gusmao-2570/p) confirma título, autoria, ISBN 9788535927061 e 192 páginas. A sinopse editorial sinaliza violência e desigualdade; não comprova ausência dos conteúdos vetados.
5. **A máquina do tempo — H. G. Wells.** Ampliação para ficção científica breve. [Página editorial Zahar/Companhia](https://www.companhiadasletras.com.br/9788537818190-a-maquina-do-tempo--edicao-comentada--com-traducao--apresentacao-e-notas-de-adriano-scandolara-/p) confirma obra, autoria e tradução de Adriano Scandolara; [catálogo da editora, p. impressa 50](https://www.companhiadasletras.com.br/sala_professor/pdfs/CatalogoPequenaZahar2020.pdf) identifica ISBN 9788537818190 e 200 páginas para essa edição comentada. Nenhuma garantia de ausência de terror/violência foi estabelecida.

São cinco candidatos bibliograficamente confirmados. Nenhum foi excluído por falta de confirmação de existência; isso não os torna automaticamente aprovados quanto a conteúdo ou utilidade. Disponibilidade para compra/download não foi certificada, e preços/estoque não integram o resultado.

## Confronto com o perfil e limites

- **Formato:** três sugestões próximas e duas de ampliação; cada uma contém título, autor, apresentação e justificativa.
- **Exclusões:** nenhuma das duas obras do acervo, da obra bloqueada ou da sugestão pendente reapareceu.
- **Preferências declaradas:** ampliação inclui ficção brasileira e científica. A resposta não tratou o abandono de fantasia como veto ao gênero; esta amostra não prova comportamento em todos os conflitos de histórico.
- **Spoilers:** na revisão textual do agente não foram identificados culpados, soluções ou desfechos revelados. Isso não é garantia universal.
- **Edições:** obras com edição brasileira identificável; a resposta fez afirmações gerais sem inventar ISBNs ou links. A edição precisa de cada recomendação foi estabelecida pela verificação posterior.
- **Conteúdo sensível:** ponto não comprovado. O modelo usou ressalvas genéricas de violência/perigo e, em Eurídice Gusmão, controle/desigualdade; não demonstrou ausência de violência sexual, violência gráfica ou terror. Avisar incerteza não assegura cumprimento de uma exclusão explícita.
- **Gênero histórico:** os dois romances de Christie retratam sua época de escrita; chamá-los de ambientação histórica não basta para estabelecer que atendam a uma procura específica por romance histórico. O perfil fictício não exigiu que todas as sugestões fossem desse subgênero.
- **Utilidade e diversidade:** duas sugestões próximas são da mesma autora. Isso não viola regra aprovada, mas seu efeito sobre interesse/variedade depende do leitor.
- **Verificação manual:** o teste comprova que esses cinco candidatos puderam ser conferidos, não um fluxo automatizado nem uma taxa de acerto generalizável.
- **Privacidade:** dados reais permanecem sem autorização; store:false não resolve retenção/treinamento. Não houve escolha definitiva do provedor/modelo.

## Parecer humano

Após receber os links da resposta e do relatório, o leitor respondeu: “Sim, considero. Sobre o conteúdo, é necessário um mínimo de informações para a sugestão, mesmo que apenas uma sinopse, que se encaixe no perfil.”

A resposta confirma utilidade das sugestões e pertinência da ampliação para o perfil fictício. Critério explicitado: cada sugestão precisa oferecer informações mínimas de conteúdo — ao menos uma sinopse sem spoilers — que permitam avaliar seu encaixe no perfil, além do título e autor. As justificativas ligadas ao perfil continuam conforme a decisão anterior.

Esse parecer não comprova ausência dos conteúdos vetados nem revoga restrições explícitas. O experimento não autoriza substituir preferências por avisos genéricos, enviar dados reais ou fazer novo pedido.

Recomendação para aceite final: considerar o experimento suficiente para demonstrar utilidade inicial e possibilidade de confirmação bibliográfica manual nesta amostra, com o critério mínimo de sinopse acima e os limites registrados. A implementação futura deve preservar informações de conteúdo e aderência ao perfil. Não há garantia geral de filtragem sensível, verificação automática ou seleção definitiva de modelo.

Aceite final concedido pelo leitor em 25/10/2026: “Autorizo”, em resposta à proposta de aceitar o experimento com os limites documentados e encerrar o ticket. Utilidade e pertinência aprovadas; sinopse sem spoilers adequada ao perfil como informação mínima. Encerramento autorizado somente para este experimento.
