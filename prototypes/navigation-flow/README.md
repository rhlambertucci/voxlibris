# Protótipo de navegação — biblioteca, recomendação e leitura

Artefato descartável do ticket [#11](https://github.com/rhlambertucci/VoxLibris/issues/11). Não é implementação da primeira versão e não deve virar código de produção.

**Pergunta que ele tenta responder:** uma navegação simples permite criar o perfil, cadastrar livro com ou sem arquivo, organizar em bibliotecas, avaliar, pedir recomendações, escolher leitura e iniciar ou retomar a narração — incluindo internet ausente, arquivo incompatível, voz ainda não baixada e falhas recuperáveis — com hierarquia, controles essenciais e acessibilidade compreensíveis?

## Como abrir

Duas opções, ambas sem build e sem servidor obrigatório:

1. Abra `index.html` com duplo clique. Tudo (HTML, CSS, JS, ícones) está no arquivo.
2. Ou, para testar em outro aparelho na mesma rede:
   ```
   python -m http.server 8765 --bind 127.0.0.1
   ```
   e acesse `http://127.0.0.1:8765/index.html`.

O protótipo é uma tela de celular emoldurada. À direita ficam o roteiro, o simulador de estados, os controles de acessibilidade e o campo de anotações. Em telas estreitas, o painel vira uma folha aberta pelo botão no rodapé.

### Variantes

A pílula no rodapé do celular alterna entre três navegações. Também dá para abrir direto com `?variant=A`, `?variant=B` ou `?variant=C`.

| Variante | Ideia | Home |
| --- | --- | --- |
| **A · Abas** | barra inferior fixa (Estante, Descobrir, Perfil) e uma home de retomada | “Continuar ouvindo” no topo, estante abaixo |
| **B · Mesa** | a mesa de leitura: o que está aberto manda | capa grande em andamento, atalhos para acervo e descobrir |
| **C · Estante** | a estante primeiro, sem barra inferior | segmento no topo, capas e filtros na primeira dobra |

As telas de detalhe são as mesmas nas três: livro, cadastro, avaliação, recomendações, leitor, perfil, bibliotecas e ajustes. A comparação é só de hierarquia e ponto de entrada.

## Roteiro de seis passos

O painel tem os seis atalhos. A ordem sugerida é de baixo para cima na tela do celular, mas cada passo abre direto.

1. **Criar o perfil no primeiro uso** — três telas: o que você lê, o que quer evitar, como quer ser tratado. O perfil pode ser refeito depois em Ajustes.
2. **Cadastrar um livro sem arquivo** — “Cadastrar manualmente”, “Agora não” no arquivo, título e autor. O livro entra no acervo como “quero ler” e o detalhe oferece “Adicionar arquivo”.
3. **Cadastrar um livro com arquivo** — importe EPUB ou PDF; com o simulador “PDF digitalizado” ligado, o PDF cai no estado de arquivo sem texto.
4. **Organizar em bibliotecas e avaliar** — no detalhe do livro, “Organizar” abre as bibliotecas; “Avaliar” (ou “Revisar avaliação”) pede quatro critérios. A nota geral é a média dos critérios preenchidos, com uma casa e arredondamento para cima.
5. **Pedir recomendações, com e sem internet** — “Descobrir” pede cinco sugestões (três próximas, duas para ampliar). Desligue a internet no simulador: a lista anterior continua e o pedido novo explica por que não pode ser feito.
6. **Escolher leitura e iniciar ou retomar a narração** — “O que ler agora” e o leitor. No leitor, voz, velocidade, ponto de retomada e o botão de falha simulada.

## Estados simulados

Os interruptores do painel valem para o app inteiro e não recarregam a tela.

- **Internet desligada** — busca e novas recomendações param. Acervo, bibliotecas, avaliações, pontos de leitura e a última lista continuam. A narração já baixada continua; baixar voz nova não.
- **Voz Alex não instalada** — o leitor avisa, oferece baixar e, offline, explica que o download precisa de conexão.
- **PDF digitalizado** — o próximo arquivo importado vem sem texto. A tela nomeia o problema e oferece as saídas: cadastrar sem arquivo ou tentar outro arquivo.
- **Falha na narração** — a próxima reprodução para alguns segundos depois e mostra “retomar do ponto”, sem perder o capítulo.

## Acessibilidade

O painel controla de verdade: tema Papel ou Noturno, texto a 100%, 112% ou 125%, movimento reduzido. A checklist lembra o que observar: ordem de foco, retorno do foco ao fechar uma folha, alvos de 44 px, nomes em botões de ícone, contraste nos dois temas e nada cortado a 125%.

O leitor de tela não é simulado. A marcação ARIA, os rótulos e o foco são reais — vale percorrer com Tab e, se quiser, com NVDA ou VoiceOver.

## O que preciso saber de você

1. Qual variante parece mais natural para **voltar a ler** sem pensar? A barra inferior (A), a mesa (B) ou a estante (C)?
2. Em **Bibliotecas**, ficou claro que a biblioteca é uma coleção temática e que o livro continua no acervo fora dela? O texto de apoio ajudou ou sobrou?
3. Um livro **sem arquivo** parece incompleto ou apenas um livro que ainda não tem narração? O botão principal “Adicionar arquivo” é o certo?
4. A **nota geral** como média dos critérios preenchidos (8,1 com 4/4) faz sentido? Faltou dizer quantos critérios foram usados?
5. **Cinco recomendações** por pedido (três próximas, duas para ampliar) é quantidade certa? “Agora não” como adiamento recuperável ficou claro?
6. Algum **estado de falha** virou beco sem saída ou exigiu explicação demais?
7. No **leitor**, voz e velocidade ficaram alcançáveis com o polegar? A hierarquia entre capítulo, ponto e controles está certa?
8. Onde a **acessibilidade** travou: foco, contraste, 125%, alvo pequeno, rótulo ambíguo?

## Limites conhecidos

- Dados só em memória: recarregar reinicia tudo. “Reiniciar demonstração” faz isso de propósito.
- Não há áudio real. A narração é um relógio simulado, com pausa, velocidade e falha programada.
- A importação escolhe um arquivo de exemplo; nada é lido do disco nem enviado a lugar algum.
- Não há backend, conta, sincronização nem persistência entre abas.
- O tema creme é escolha deliberada (mundo de papel e tinta). O tema Noturno é o contraponto; se o contraste incomodar em algum ponto, isso é achado, não bug de implementação.

## Arquivos e reconstrução

```
index.html     artefato final, autocontido (é o que se abre)
shell.html     estrutura, CSS e painel; contém o marcador /* APP_SCRIPT */
app.js         ícones, dados de exemplo e estado
app2.js        render, variantes de home, acervo e livro
app3.js        cadastro, avaliação, recomendações, leitor, perfil, onboarding, ajustes
app4.js        folhas, eventos, fluxos do painel e inicialização
bundle.js      concatenação de app*.js (gerada)
build.ps1      reconstrói bundle.js e index.html em UTF-8 sem BOM
```

Para reconstruir depois de editar os pedaços:

```
powershell -ExecutionPolicy Bypass -File build.ps1
```

O script usa `[System.IO.File]` com `UTF8Encoding($false)`. Não use `Get-Content`/`Set-Content` no PowerShell 5.1: eles corrompem os acentos.
