# Issue #44 — restauração protegida

## Escopo e fronteiras

Base: `0431227` (`master`, exportação #43 integrada). Implementação na branch
`feat/44-restauracao-protegida`. Referências: Issue #44 e spec #24, trecho
“Backup e restauração”. Os testes passam pelos casos de uso públicos `Restores`;
Room/arquivos e UI Android têm testes instrumentados separados dos testes JVM.
Formato e protocolo de recuperação: `docs/backup-format.md`.

## Validação local

Ambiente: Windows/PowerShell, JDK 17, SDK Android em `C:/Android/Sdk`.
Os primeiros ciclos registraram falhas de compilação pela ausência de `Restores`
e depois de `RoomRestoreStore`, seguidas de implementação e compilação verde.
O teste JVM positivo também detectou tentativa de remover o arquivo cifrado ainda
aberto no Windows; a leitura agora é encerrada antes da validação/limpeza do ZIP.

Comandos a partir de `android/`:

```powershell
$env:ANDROID_HOME = 'C:/Android/Sdk'
.\gradlew.bat :app:testDebugUnitTest --tests br.com.voxlibris.backup.RestoresTest --console=plain
.\gradlew.bat :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

Rodada integrada local final: **139 testes JVM, zero falhas/erros**, lint e montagem
dos APKs de aplicativo/testes bem-sucedidos. Os dez testes de `RestoresTest`
também passaram isoladamente. Compilação Kotlin dos testes Android passou;
isso não equivale à execução instrumentada descrita adiante.

Correções do review: um teste pelo caso de uso público reproduziu a rejeição de
uma exportação de produção com dois documentos sintéticos de 129 MiB (258 MiB
extraídos). Passou após trocar os tetos do contêiner/documentos/expansão por
verificações de espaço em disco. Outro teste lê uma entrada inválida acima de
128 MiB e confirma rejeição por formato, limpeza e manutenção do estado atual.
São testes de contêiner com persistência substituída, não de parsing EPUB/PDF.
A regex de documentos agora é compartilhada por exportação, inspeção e validação
Room. Foram removidos a API e o controle de recuperação manual da cópia preventiva;
continuam os testes de rollback automático e de recuperação da voz na reabertura.

## Execução Android e pendências

Em 29/10/2026, `RestorePersistenceTest` (4 testes) e `RestoreUiTest` (1 teste)
foram executados no Galaxy S24 FE (`SM-S721B`, Android 16): **5/5 passaram em
85,257 segundos**. A restauração cobriu documentos incluídos e ausentes, além da
coluna reservada `references` preenchida. O teste de UI verificou inspeção,
cancelamento e confirmação. O primeiro ciclo revelou que o teste de persistência
reutilizava uma fonte Room fechada na segunda iteração; a fonte passou a ser
criada com o banco aberto de cada iteração antes da execução bem-sucedida. As
assinaturas do aplicativo instalado e do APK de debug foram conferidas antes da
atualização. Saída: `C:/Android/issue44-pr-instrumentation.log` no ambiente local.

O roteiro de aceite manual ainda falta neste aparelho.

Na tentativa anterior, o Galaxy S24 FE estava conectado na descoberta de 28/10/2026,
mas deixou de aparecer em `adb devices` antes da instalação desta entrega. As
tentativas de instalar os APKs e executar `RestorePersistenceTest` retornaram
`device not found`; **nenhum teste instrumentado de restauração foi executado**
nessa tentativa. Um emulador local API 36 foi tentado sem janela e não chegou a
ficar disponível no ADB. Compilação de testes não comprova comportamento real.

Os testes usam bancos nomeados e diretórios isolados, com limpeza desses dados ao
final. Não restauram nem removem o acervo pessoal do aplicativo. Exceções de I/O
simulam falta de espaço; o armazenamento do leitor não deve ser lotado de propósito.
O erro de interrupção nos hooks não mata o processo: exercita rollback/reabertura
e a decisão do diário, não prova resistência a toda interrupção física.

Para repetir a suíte e executar o teste de UI em aparelho autorizado:

```powershell
adb devices -l
adb -s <serial> install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w -r -e class br.com.voxlibris.RestorePersistenceTest,br.com.voxlibris.RestoreUiTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
```

Registrar modelo, versão Android, saída e duração. Confirmar a assinatura antes de
atualizar uma instalação pessoal; não desinstalar nem limpar dados para contornar
incompatibilidade de assinatura.

## Roteiro manual no S24 FE

Usar somente acervo de QA ou backup pessoal previamente verificado e autorizado.
Não restaurar sobre o acervo pessoal sem confirmação do leitor.

1. Criar livro com EPUB/PDF, coleção, avaliação, leitura, perfil, conversa, lista e
   ponto; selecionar Dora, guardar sentinelas de credencial e recursos de voz.
2. Exportar uma cópia com documentos e outra sem documentos. Preservar ambas.
3. Acrescentar um livro posterior. Em Perfil, escolher a cópia, tentar senha errada
   e um arquivo truncado; verificar que nada foi substituído.
4. Inspecionar a cópia válida; conferir resumo e recursos ausentes. Escolher
   **Manter dados atuais** e verificar que o livro posterior continua presente.
5. Inspecionar novamente e confirmar **Substituir todos os registros**. Verificar
   ausência do livro posterior, todos os conjuntos restaurados e ponto textual;
   conferir voz selecionada e preservação dos recursos/credencial locais.
6. Repetir com a cópia sem documentos no mesmo aparelho: documento só é disponível
   com hash e tamanho corretos. Em diretório/aparelho de QA novo, deve ser anunciado
   como ausente; autenticar, instalar a voz e reimportar o arquivo idêntico para ler.
7. Executar os casos instrumentados de falha após remoção dos registros e de
   interrupção antes/depois do commit da preferência; reabrir o banco e conferir
   estado inteiro anterior ou restaurado, nunca mistura. Verificar cópia `READY`
   anterior e permanência dos backups de origem.
   Em Perfil, verificar que não há controle de histórico/rollback manual; a
   recuperação de falhas ocorre automaticamente pela transação e pelo diário.
   Enquanto o diário estiver pendente, seleção de outra voz deve ser recusada;
   após recuperação, selecionar Santa e reabrir sem perder a nova escolha.
8. Confirmar que áudio não é retomado usando referências antigas e que as saídas
   de regeneração/reimportação continuam disponíveis. Testar seletor SAF real,
   acessibilidade e fechamento/reabertura manual do aplicativo.

**O teste instrumentado de UI e o aceite manual permanecem pendentes.** Não fechar
a Issue #44 nem afirmar aceite completo apenas com os testes já executados.
