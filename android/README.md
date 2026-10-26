# VoxLibris Android — acervo offline

Implementação das issues [#25](https://github.com/rhlambertucci/voxlibris/issues/25), [#26](https://github.com/rhlambertucci/voxlibris/issues/26), [#27](https://github.com/rhlambertucci/voxlibris/issues/27) e [#28](https://github.com/rhlambertucci/voxlibris/issues/28), subordinadas à [spec #24](https://github.com/rhlambertucci/voxlibris/issues/24). Os protótipos não são dependências deste aplicativo.

## Construir e executar

Requer JDK 17 e Android SDK com plataforma 36/build-tools 36.0.0. Defina `ANDROID_HOME` ou `sdk.dir` em `local.properties` (não versionado). A partir desta pasta:

```powershell
.\gradlew.bat :app:assembleDebug
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> shell am start -n br.com.voxlibris/.MainActivity
```

O APK de desenvolvimento fica em `app/build/outputs/apk/debug/app-debug.apk`. A identidade estável é `br.com.voxlibris`; versão inicial 1 / 0.1.0; mínimo técnico API 26, alvo/API de compilação 36. Garantia de aceite inicial restrita ao S24 FE Android 16.

Este APK usa a chave de desenvolvimento local do Android. Atualizações de teste precisam usar essa mesma chave e `adb install -r`, sem desinstalar o aplicativo. Não distribuir esse artefato como release definitiva. A assinatura de distribuição exige uma chave protegida e preservada fora do Git, versão crescente e ensaio de atualização/backup conforme a spec; nenhuma chave ou senha está no repositório. Trocar de assinatura exige um plano de transição antes de colocar dados definitivos no aplicativo.

## Comportamento e persistência

- Início, Acervo, Descobrir e Perfil disponíveis sem conta. Descoberta, perfil literário, arquivos e narração mostram limites explícitos desta fatia.
- Cadastro/edição de título e autoria (vazia significa desconhecida), capa, sinopse, gênero, idioma, editora, ano e ISBN. Livro é obra, independente de arquivo; outras edições/traduções podem corrigir o mesmo ID, sem criar outra avaliação.
- Duplicata possível: título normalizado (acentos, caixa, pontuação e espaços) com autoria coincidente/desconhecida, ou ISBN coincidente ignorando separadores. O aviso é heurístico: não identifica toda tradução/título alternativo. O leitor revisa ou salva separado, sem fusão automática.
- `Catalog` é a fronteira pública de regras do acervo; `BookStore` é a fronteira do armazenamento de livros e das configurações locais de apresentação. Room executa leitura de candidatos e gravação na mesma transação. UUID estável por obra, banco `voxlibris.db`, esquema v4 exportado em `app/schemas/`, com migrações automáticas Room v1→v2→v3→v4 declaradas e sem fallback destrutivo.
- `Libraries` contém os casos de uso públicos de bibliotecas; `LibraryStore` delimita sua persistência. Bibliotecas são coleções temáticas: criar, renomear, consultar e excluir funciona offline. Nos detalhes do livro, Organizar em bibliotecas permite selecionar várias ou nenhuma e confirmar todas as associações juntas. Todos os livros continuam no Acervo. Excluir coleção exige confirmação e apaga somente a coleção e suas associações; retirar uma associação preserva livro, metadados e capa. As operações de coleção não escrevem nem excluem linhas de livros ou leituras.
- `Readings` contém os casos de uso públicos de situação e histórico; `ReadingStore` delimita sua persistência. Quero ler é a sugestão inicial, sem criar leitura nem datas. Nos detalhes do livro, Alterar situação permite confirmar quero ler, lendo, pausado, concluído ou abandonado. `changeStatus`, `recordExternal`, `correctReading` e `startReread` exigem `confirmed = true`; sem isso retornam `ConfirmationRequired` sem gravar. O contrato `onReaderEvent(FILE_OPENED/END_REACHED)` apenas consulta: abrir um arquivo ou chegar ao fim nunca confirma uma mudança.
- Cada tentativa de leitura tem ID e número sequencial próprios. Pausar/retomar/concluir/abandonar atualiza a tentativa atual. Voltar a Quero ler preserva o histórico; para voltar a ler após conclusão/abandono, Iniciar releitura acrescenta outra tentativa com datas vazias. Registrar leitura externa também acrescenta registro e define a situação atual, inclusive sem arquivo. Editar leitura permite corrigir situação/datas; editar uma leitura anterior não altera a situação da mais recente. Não há relógio ou preenchimento automático; datas opcionais usam dia/mês/ano, com validação de calendário e término anterior ao início. Apagar o texto restaura a ausência.
- Situação e histórico usam tabelas próprias com chaves estrangeiras para o livro e número único por livro. Gravação de tentativa/situação e consulta do histórico são transacionais. A migração v2→v3 só acrescenta tabelas: livros existentes permanecem sem leitura presumida. As operações de leitura não escrevem no cadastro, capa, coleções ou avaliação. Não existe avaliação por releitura nem cópia de avaliação no registro de leitura.
- `Ratings` contém os casos de uso públicos da avaliação; `RatingStore` delimita sua persistência. Cada obra tem uma avaliação atual revisável, identificada somente pelo ID do livro, independente de biblioteca, edição/tradução e releitura. Narrativa, fluidez, ideia e impacto admitem ausência ou notas de 0 a 10 em passos de 0,5. Comentário é opcional e pode existir sem notas. A média usa somente notas preenchidas, pesos iguais e `BigDecimal` com uma casa decimal e `HALF_UP`; zero participa. Média e contagem são derivadas, sem campo editável ou coluna persistida. Exemplos: 8/7,5/9/8 → 8,1 (4/4); 8/9 → 8,5 (2/4); 8/8,5 → 8,3 (2/4). Todos vazios mostram Sem avaliação (0/4).
- Nos detalhes, Avaliar livro/Revisar avaliação mostra a situação de leitura disponível, sem exigir conclusão. O formulário aceita vírgula ou ponto, recalcula a prévia ao alterar/apagar notas e bloqueia salvamento de valores inválidos. Salvar avaliação confirma a revisão inteira; Cancelar avaliação descarta o rascunho. Voltar pede confirmação de descarte; rotação preserva o rascunho no ViewModel, sem garantia após encerrar o processo. Uma falha de escrita preserva dados e rascunho para nova tentativa. A tabela `ratings` tem chave primária/estrangeira por livro; a migração v3→v4 acrescenta somente essa tabela e não inventa avaliações. Nenhuma integração de IA está presente ou recebe acesso de escrita à avaliação.
- Associações têm chave composta e chaves estrangeiras para livro/biblioteca; cascatas excluem apenas associações. Troca de associações, validação das referências e exclusão de coleção usam transações. Atualizações usam `Upsert`, preservando associações existentes.
- Capa escolhida pelo seletor Android, reduzida a até 640 px/300 KB e copiada como JPEG para a própria linha do livro. Capa/metadados são confirmados juntos; o acesso à imagem original não é necessário depois. Não são solicitadas permissões de armazenamento ou internet.
- Temas Papel/Noturno guardados no Room. Formulário permanece em memória do ViewModel em rotação e falhas de gravação. Sair exige confirmação; rascunho ainda não salvo não é garantido após encerramento do processo.
- Sem logs de conteúdo pessoal, integração online ou backend. Backup automático e transferência pelo sistema excluídos; exportação protegida será outra fatia da spec. Não desinstalar nem limpar dados para atualizar.

## Integração contínua

O workflow `.github/workflows/android.yml` roda em todo `pull_request` e em `workflow_dispatch`, com JDK 17, plataforma 36, build-tools 36.0.0 e cache do Gradle. Ele executa, a partir de `android/`, o mesmo comando local:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

Equivalente POSIX usado no runner: `sh gradlew :app:testDebugUnitTest :app:lintDebug --console=plain`. O `gradlew` é versionado com bit executável (`100755`). Teste unitário quebrado ou erro de lint reprovam o check; avisos de lint não reprovam. O workflow não usa credenciais, não roda `connectedDebugAndroidTest` e não exige aparelho. Relatórios de teste e lint são publicados no artefato `android-reports` em toda execução, inclusive nas que falham.

As convenções de shell do projeto (PowerShell no Windows) estão em [`docs/agents/windows-powershell.md`](../docs/agents/windows-powershell.md).

## Verificações

```powershell
# Compilação Kotlin e testes unitários em um único caso de uso público
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests br.com.voxlibris.catalog.CatalogTest
# Suíte e análise estática
.\gradlew.bat :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug
# Reinício entre dois processos de instrumentação (APKs já instalados)
.\verify-process-persistence.ps1 -Serial <serial> -Adb <caminho-do-adb>
```

Os testes unitários usam dublê de armazenamento: cadastro offline, validação, correção sem trocar identidade, duplicata decidida pelo leitor, ISBN e falha. `CatalogPersistenceTest` usa Room em disco: metadados/capa/tema após fechar e reabrir e rollback real após uma falha injetada depois do SQL. `ProcessPersistenceTest` pode gravar e consultar em processos diferentes pelo script. Esses bancos têm nomes próprios; o script não apaga o acervo do leitor.

`LibrariesTest` usa dublê e verifica os casos de uso públicos de coleções e preservação. `LibrariesPersistenceTest` usa Room real em disco: múltiplas associações, renomeação, edição do livro, exclusão e retirada após reabertura, rollback depois do SQL e rejeição de associações órfãs/duplicadas. A migração parte do JSON v1 versionado, preserva metadados/capa/tema e permite organizar o livro antigo no esquema novo. Os JSONs são assets somente do APK de testes.

`ReadingsTest` verifica confirmação, todos os estados, eventos do futuro leitor sem escrita, datas opcionais/editadas, ordem das datas, releituras e falha usando dublê. `ReadingsPersistenceTest` repete os casos com Room real em disco, incluindo reabertura, rollback após gravar leitura e situação e migração do JSON v2 com preservação de livro/capa/tema/coleções. `ProcessPersistenceTest` também confere duas leituras, situação pausada e datas vazias/informadas após término do processo pelo script. `ReadingsUiTest` percorre confirmação/cancelamento, leitura externa, data inválida/correção e releitura em Compose + Room nos temas Papel/Noturno com fonte 130%; grava capturas em `files/qa` do armazenamento externo do app de teste.

`RatingsTest` verifica as regras pelos casos de uso públicos com dublê: exemplos normativos, empate para cima, zero/vazio, alteração/remoção, comentário, notas inválidas, livro ausente, falha e cancelamento. `RatingsPersistenceTest` verifica Room real em disco, revisão única entre coleções/edição/releitura, reabertura, rollback após SQL e migração do JSON v3 preservando os dados anteriores sem avaliações presumidas. `ProcessPersistenceTest` verifica também avaliação revista, comentário, média e critérios após encerrar o processo. `RatingsUiTest` percorre cadastro/revisão, prévia imediata, vírgula decimal, erro, descarte e zero/vazio nos temas Papel/Noturno com fonte 130%; grava capturas em `files/qa`.

Aceite físico da #28 no S24 FE Android 16 (pendente de execução humana): em modo avião, avaliar livro sem arquivo durante Lendo, depois de Concluído e de Abandonado; conferir situação junto à avaliação. Informar os três exemplos normativos e conferir média/contador; apagar/alterar notas, incluir zero e deixar todos vazios com comentário. Tentar nota 7,25 e fora do intervalo, cancelar uma revisão e voltar com rascunho aberto. Salvar, encerrar/reabrir e conferir os dados. Associar o mesmo livro a duas bibliotecas, retirar/excluir uma coleção, corrigir edição/tradução no mesmo cadastro e iniciar releitura; conferir a única avaliação preservada e revisável. Percorrer Papel/Noturno com fonte ampliada e teclado aberto. Emulador e testes automatizados não substituem esse aceite.

Aceite físico da #27 no S24 FE Android 16 (pendente de execução humana): em modo avião, cadastrar livro sem arquivo, verificar Quero ler, escolher Lendo e cancelar; confirmar Lendo, Pausado, Concluído e Abandonado; encerrar/reabrir entre alterações. Registrar leitura externa com datas vazias, corrigir uma data, apagar outra e conferir que continuam ausentes após reinício. Concluir e iniciar releitura; conferir histórico anterior, metadados, capa e coleções preservados e datas novas vazias. Editar uma leitura anterior preservando a situação atual. Percorrer Papel/Noturno com fonte ampliada, teclado e cancelamento/voltar. A abertura/fim de arquivo é verificada pelo contrato dos casos de uso; o percurso com arquivo real depende da futura implementação do leitor.

Aceite da #26 no S24 FE Android 16 (pendente de execução humana): em modo avião, criar duas bibliotecas, associar o mesmo livro às duas, renomear uma, retirar uma associação, excluir a outra coleção e conferir que o livro continua em Todos os livros com seus dados. Encerrar/reabrir entre as operações confirmadas; conferir também livro sem coleção, cancelamento da exclusão, temas Papel/Noturno e fonte ampliada. Emulador e testes automatizados não substituem esse percurso físico.

`CatalogUiTest` exercita Compose + Room isolado: título obrigatório com foco, autor desconhecido, cadastro, detalhe, edição, acervo, temas e destinos. O aparelho deve estar desbloqueado. A instrumentação pode ser executada diretamente para preservar suas capturas antes da limpeza de instalação feita pelo Gradle:

```powershell
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
adb -s <serial> pull /sdcard/Android/data/br.com.voxlibris/files/qa <pasta-local>
```

Aceite humano no S24 FE: ativar modo avião; cadastrar e corrigir uma obra; escolher/remover capa; revisar/salvar possível duplicata; encerrar/reabrir; conferir acervo e tema. Percorrer ambos os temas com fonte ampliada, conferir rótulos, ordem de foco e controles com teclado aberto. A validação com TalkBack foi adiada por decisão do leitor e está registrada na #47; ela não é requisito da #25, e o critério de leitor de tela real da #46 permanece em aberto. Testes automatizados não substituem esse aceite humano.

## Dependências e condições verificadas

Versões fixadas para uma combinação compilada, sem exigir a versão mais recente de cada pacote. Fontes oficiais consultadas em 25/10/2026:

- [AGP 9.0.1](https://developer.android.com/build/releases/agp-9-0-0-release-notes): JDK 17, Gradle 9.1.0, Kotlin integrado 2.2.10, build-tools 36.0.0. Plugin Compose 2.2.10 acompanha o compilador Kotlin. [Gradle](https://github.com/gradle/gradle/blob/master/LICENSE) e ferramentas Android usam Apache-2.0; o SDK também tem termos próprios aceitos na instalação do ambiente.
- [Room 2.8.5](https://developer.android.com/jetpack/androidx/releases/room), KSP 2.3.12, [Activity Compose 1.13.0](https://developer.android.com/jetpack/androidx/releases/activity), Lifecycle 2.9.4, Compose BOM 2025.10.00 (Material3 1.4.0), Kotlin e coroutines: Apache-2.0, conferida nos POMs dos artefatos. Room já fornece suporte a coroutines no runtime, sem `room-ktx` adicional. Preservar licenças/notices na distribuição.
- JUnit 4.13.2 (EPL-1.0), AndroidX Test runner 1.7.0/ext 1.3.0 e Compose UI Test (Apache-2.0), apenas para testes. Coroutines-test 1.10.2, apenas testes; runtime resolvido em 1.9.0 pela árvore de dependências.
- Consulta ao [OSV](https://osv.dev/) das 105 coordenadas Maven únicas identificadas na árvore `debugRuntimeClasspath`: nenhuma vulnerabilidade conhecida retornada na consulta desta execução. Isso depende da cobertura do catálogo e não é garantia de ausência de vulnerabilidades.

Lint sinaliza versões mais novas de ferramentas/dependências e alvo Android mais recente; o alvo 36 é intencional para o aparelho/spec desta fatia. Sem integração presumida com Readium, PDF.js, TTS ou IA.
