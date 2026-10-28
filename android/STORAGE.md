# Armazenamento e exclusões — #42

Em **Perfil → Armazenamento**, Atualizar espaço mede os bytes locais de documentos EPUB/PDF, vozes/modelos, áudio preparado e temporários/cache. Inclui arquivos ainda presentes após uma limpeza interrompida; não confundir tamanho em bytes com blocos alocados pelo sistema. O espaço disponível é o do volume privado. Os 125–150 MB por livro são uma estimativa variável de áudio, nunca teto ou limite de importação.

Nos detalhes do livro:

- **Remover áudio preparado** preserva documento, cadastro/capa, bibliotecas, avaliação, histórico, perfil e ponto. Um novo preparo pode regenerar o áudio. Cópias idênticas compartilham segmentos: a confirmação explica que preparos dessas cópias também podem precisar regenerar áudio.
- **Remover somente arquivo** retira a cópia privada atual e preserva todos os registros, inclusive pontos por identidade do arquivo e áudio preparado. O mesmo arquivo reimportado recupera seu ponto. Arquivos idênticos ainda vinculados a outro livro são mantidos fisicamente. O original em Downloads não é removido.
- **Excluir livro** exige confirmação explícita das perdas: cadastro/capa, associações, avaliação, histórico, pontos, documento e áudio do livro. A confirmação oferece remover só o arquivo como alternativa. As coleções e o perfil são preservados. Nenhuma dessas ações apaga backups exportados ou dados no provedor.

Não há remoção automática de documentos, nem varredura que apague documentos órfãos por presunção. A importação continua publicando uma cópia completa antes de alterar sua referência. A preparação mantém apenas segmentos confirmados após falha de espaço. Leituras e preparos em uso impedem remoções; feche o leitor e aguarde a importação terminar antes de tentar novamente.

## Falhas e retomada

O esquema Room v13 acrescenta somente `pending_file_removals`, com migração aditiva v12→v13. Uma transação invalida os registros selecionados e registra os caminhos cuja limpeza foi autorizada. Somente após o commit os arquivos sem referências são removidos. Falha de SQL preserva registros e arquivos; falha física após o commit é apresentada como alteração salva com limpeza pendente. **Tentar concluir limpeza** retoma a fila após reabrir o app. Cada caminho é validado e suas referências são conferidas novamente: reimportar o mesmo documento antes da tentativa protege a nova referência.

Uma interrupção após o commit pode deixar bytes pendentes, sem registros apontando para arquivos parcialmente apagados. As operações são serializadas com importações e recusam remoção durante leitura/preparo. O inventário é uma medição momentânea e pode variar enquanto arquivos são importados ou vozes são obtidas.

## Verificação

`StorageManagementTest` exercita os casos de uso com armazenamento controlado: confirmação, remoções independentes, falha de gravação, limpeza pendente, livro ausente e operação em uso. `StoragePersistenceTest` usa Room em disco e arquivos privados reais: reabertura, preservação de avaliação/histórico/perfil/ponto, documentos compartilhados, reimportação antes de retomar limpeza, rollback por trigger SQL, migração do JSON v12 e regeneração com Opus Android e PCM sintético. A falha de unlink é controlada na fronteira de arquivos; não simula esgotamento real do volume.

`StorageUiTest` percorre inventário, cancelamento, alternativa de remover só arquivo e confirmação de exclusão em Compose + Room, Papel/Noturno e fonte 130%, com capturas em `files/qa/storage`. O teste usa EPUB controlado; PCM sintético não comprova qualidade de voz.

Validação em 27/10/2026: 121 testes unitários aprovados; lint sem erros (22 avisos); sete testes de persistência e um percurso de interface aprovados no emulador Android 16/API 36. As quatro capturas em Papel/Noturno com fonte 130% foram inspecionadas. A instrumentação usou o mesmo código com identificadores temporários `br.com.voxlibris.storageqa` e `.storageqa.test`, configurados por init script externo ao repositório para evitar colisão com outra instrumentação no emulador compartilhado. Isso não altera o identificador de produção nem comprova aceite físico ou anúncio por leitor de tela real.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=br.com.voxlibris.StoragePersistenceTest,br.com.voxlibris.StorageUiTest' --console=plain
```

## Aceite físico no S24 FE — pendente

1. Com livros EPUB e PDF reais, avaliação, histórico e ponto, abrir Perfil → Armazenamento. Conferir as quatro categorias e atualizar após cada remoção.
2. Remover áudio de um livro; encerrar/reabrir e conferir documento, cadastro, avaliação, histórico e ponto. Preparar novamente e ouvir do mesmo ponto.
3. Remover só o arquivo; conferir livro e registros. Reimportar a mesma cópia e retomar. Repetir com uma cópia idêntica em dois cadastros e conferir o outro livro.
4. Abrir Excluir livro, ler as perdas, cancelar e testar a alternativa de remover só arquivo. Depois confirmar a exclusão de um livro de teste; conferir coleções e perfil intactos e os avisos sobre backups/provedor.
5. Verificar falha de importação/preparo com espaço insuficiente, sem apagar documentos para induzi-la. Conferir dados anteriores, aviso e nova tentativa. Interromper a limpeza e usar Tentar concluir limpeza após reabrir.
6. Repetir Papel/Noturno e fonte ampliada; conferir rótulos, rolagem, mensagens anunciadas e foco das confirmações. A execução no emulador não substitui esta demonstração no aparelho.
