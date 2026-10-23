# VoxLibris

Vocabulário da biblioteca pessoal, das avaliações e da leitura de livros.

## Language

**Livro**:
Obra cadastrada na biblioteca pessoal do leitor, que pode existir no acervo sem um arquivo para leitura. Edições e traduções da mesma obra compartilham o cadastro e a avaliação.
_Avoid_: Arquivo como sinônimo de livro.

**Biblioteca**:
Coleção temática de livros organizada pelo leitor. Um mesmo livro pode pertencer a várias bibliotecas, mantendo uma única avaliação.
_Avoid_: Pasta de arquivos, acervo separado por gênero.

**Acervo**:
Conjunto de todos os livros cadastrados pelo leitor, inclusive os que não pertencem a nenhuma biblioteca. Excluir uma biblioteca ou retirar um livro dela não exclui o livro do acervo.
_Avoid_: Biblioteca como sinônimo do conjunto de todos os livros.

**Arquivo do livro**:
Documento PDF ou EPUB associado a um livro para permitir sua leitura.
_Avoid_: Livro como sinônimo do documento anexado.

**Ponto de leitura**:
Posição de retomada da leitura em um arquivo do livro específico. Não equivale ao estado de leitura nem ao histórico de leituras; uma edição diferente pode exigir sua revisão.
_Avoid_: Estado de leitura, histórico de leituras.

**Avaliação**:
Julgamento atual do leitor sobre um livro, expresso por notas opcionais em narrativa, fluidez, ideia e impacto e por um comentário opcional. É único por livro, pode ser registrado durante ou após a leitura e pode ser revisto após uma releitura.
_Avoid_: Recomendação, nota gerada pela IA.

**Nota geral**:
Média aritmética dos critérios preenchidos na avaliação do leitor, todos com o mesmo peso. Sem critérios preenchidos, o livro está sem avaliação; a nota geral é calculada, não atribuída pelo leitor nem pela IA.
_Avoid_: Preferência inferida pela IA.

**Narrativa**:
Critério de avaliação da qualidade da construção e condução da história.

**Fluidez**:
Critério de avaliação da facilidade e do ritmo com que a leitura avança para o leitor.

**Ideia**:
Critério de avaliação do interesse e da originalidade dos temas e propostas do livro.

**Impacto**:
Critério de avaliação de quanto o livro marcou o leitor emocionalmente ou provocou reflexão.

**Estado de leitura**:
Situação atual da leitura de um livro: quero ler, lendo, pausado, concluído ou abandonado. Independe das bibliotecas às quais o livro pertence.

**Histórico de leituras**:
Registro das leituras e releituras de um livro, incluindo leituras feitas fora do aplicativo, com datas de início e término opcionais. Cada releitura preserva as leituras anteriores e mantém a avaliação atual até o leitor decidir alterá-la.
_Avoid_: Histórico de avaliações.

**Perfil do leitor**:
Conjunto global de preferências declaradas e inferidas que descrevem os interesses de leitura de uma pessoa, com contexto opcional por biblioteca ou pedido.
_Avoid_: Conta de acesso, login.

**Preferência declarada**:
Interesse, restrição ou gosto explicitamente informado pelo leitor. Prevalece sobre interpretações da IA.

**Preferência inferida**:
Interpretação da IA sobre os gostos do leitor a partir de avaliações, comentários, histórico e respostas às recomendações, sujeita à revisão do leitor.
_Avoid_: Avaliação do leitor, fato confirmado.

**Recomendação**:
Sugestão de uma obra com identificação bibliográfica verificada, apresentação sem spoilers e justificativa relacionada ao perfil ou ao contexto solicitado pelo leitor.
_Avoid_: Avaliação, disponibilidade garantida.

**Lista de recomendações**:
Conjunto de sugestões gerado para um pedido do leitor, preservado para consulta posterior.

**Recomendação adiada**:
Sugestão marcada como “Agora não”, retirada da lista atual e recuperável, sem representar desinteresse pela obra.

**Obra bloqueada para recomendações**:
Obra marcada como “Não recomendar esta obra”, excluída de novas sugestões até o leitor desfazer a ação. O bloqueio não se estende automaticamente ao autor ou ao gênero.
