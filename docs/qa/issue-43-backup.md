# #43 — exportação protegida: evidências e limites

## Ambiente e revisão

- Data: **28/10/2026**, America/Sao_Paulo.
- Base: `7de9c3cae7fe2ee7aade2cc518ce21bf40bab6dc` (`origin/master`).
- Branch: `feat/43-backup-protegido`, worktree isolado; sem alterações na `master`.
- JDK local 17, SDK/build tools 36, aplicação debug `br.com.voxlibris`.
- Aparelho físico: Galaxy **S24 FE, SM-S721B**, Android **16**, patch de segurança
  **2026-09-05**, conectado por ADB. Não é emulador nem evidência de outro modelo.
- Revisão independente Spec encontrou a seleção de voz fora do Room. Corrigido:
  `_settings.localVoice` no snapshot/fingerprint e observação do arquivo atômico.
  O teste de regressão primeiro falhou por ausência de `_settings` e passou após
  a correção. Recursos binários de voz continuam excluídos.
- Revisão independente Standards: nenhuma violação obrigatória; duas heurísticas
  opcionais (loops de cópia e tipo específico de fingerprint). Mantidos os loops
  nas três fronteiras, pois captura com hash, cifragem/inventário e publicação SAF
  têm responsabilidades distintas; não foi introduzido um helper com callbacks
  opcionais. O fingerprint continua string restrita à interface de backup, sem
  ampliar esta entrega com um tipo adicional. A ressalva documental da revisão
  foi resolvida pela inclusão deste relatório no patch final.

## Testes automatizados executados

Comando final, em `android/`:

```powershell
$env:ANDROID_HOME = 'C:/Android/sdk'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
```

**Resultado:** build bem-sucedido; **129 testes JVM**, zero falhas/erros; lint sem
erros. Os seis testes `BackupsTest` passam pela fronteira pública de exportação,
com seleção de documentos, autenticação/inspeção independente, senha errada,
adulteração, truncamento, aleatoriedade, falha/cancelamento, limpeza e revisão
capturada durante alterações. Não se alegam testes de restauração do aplicativo.

Os APKs foram instalados com `adb install -r`, mesma assinatura debug, sem
desinstalação ou limpeza de dados. Rodada física final:

```powershell
adb -s <serial> shell am instrument -w -r -e class br.com.voxlibris.BackupPersistenceTest,br.com.voxlibris.BackupUiTest br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner
```

**Resultado:** `OK (2 tests)`, **16,002 s**. Somente esses dois testes instrumentados
foram executados na rodada final, não a suíte Android inteira (que contém fluxos
de outros tickets e provedores externos).

`BackupPersistenceTest` usa Room real reaberto e arquivos reais em banco e
diretórios isolados: livro/capa, biblioteca/relação, avaliação/comentário, leitura,
perfil/recusa, contextos, conversa/análise, limite de custo, lista/item/evidência,
bloqueio, documento EPUB, ponto e preparação. Exporta com/sem documento, decifra
pela JCA independente do gravador e confere inventário, tamanhos e SHA-256.
Verifica ausência das sentinelas em credenciais, recursos de voz e pack de áudio,
sem usar credenciais pessoais nem obter modelos. Confere que a origem continua
com seu ponto e preparação completos, enquanto a cópia exige regeneração do
áudio. Falha injetada durante publicação preserva origem, recibo e backup anterior.
A seleção de voz DORA é exportada; alterá-la para SANTA torna o estado pendente,
inclusive pelo fluxo de observação de mudanças de arquivo; reverter elimina a
diferença real.

`BackupUiTest` verifica documentos ligados por padrão, escolha sem documentos,
avisos de perda/senha e rejeição de confirmação diferente antes do seletor.

## Calibração e exportação integral da fixture no aparelho

Medições da rodada física final; não são limites de desempenho nem comparação de
velocidade entre opções. Há aquecimento e variabilidade normal do aparelho.

| Opção | Iterações | Derivação final | Provider AES | Contêiner |
| --- | --- | --- | --- | --- |
| Com EPUB | 600.000 | 1.910 ms | AndroidOpenSSL | 3.992 bytes |
| Sem documentos | 600.000 | 2.000 ms | AndroidOpenSSL | 2.051 bytes |

A amostragem de 100.000 iterações foi feita no próprio aparelho. O piso de
600.000 prevaleceu sobre o alvo estimado de 750 ms; **não** se afirma que a
derivação atingiu 750 ms. A chave é PBKDF2-HMAC-SHA-256/256 bits, salt de 32 bytes;
AES-256-GCM usa nonce de 12 bytes e tag de 16 bytes. Os valores individuais são
registrados em cada manifesto. A fixture é pequena e sintética, não um acervo de
grande volume nem ensaio de bateria/pressão de armazenamento.

## Fluxo real pelo seletor Android (SAF)

Além do teste instrumentado, foi exercitado o aplicativo instalado:

1. Abrir Perfil, revisar os avisos e deixar documentos ligados.
2. Informar/confirmar senha **sintética de QA**, escolher destino pelo seletor e
   salvar um documento novo em Downloads.
3. Observar resultado `Backup exportado`, **882 bytes**, **600.000 iterações**,
   **1.580 ms**, provider **AndroidOpenSSL**.
4. Copiar o contêiner por `adb pull` e autenticá-lo fora do Android, com
   `node:crypto`/OpenSSL (`pbkdf2Sync`, `createDecipheriv`, AAD e tag). Autenticação
   passou; o ZIP de **806 bytes** foi lido por outra implementação ZIP (.NET),
   com `records.json` e `manifest.properties`, schema 13 e voz ALEX.
5. Alterar a voz para Santa no mesmo Perfil, sem fechar a tela: o lembrete mudou
   para **Há alterações ainda não exportadas**. Restaurar Alex: mudou para
   **Os registros atuais foram exportados**.

O acervo da interface estava vazio; esse ensaio comprova o caminho SAF e a
interoperabilidade, **não** substitui a exportação integral da fixture real Room
acima. Nenhum livro de teste foi acrescentado ao acervo normal. O arquivo novo
gerado em Downloads é exclusivamente de QA; nenhum arquivo anterior foi aberto
para escrita. A senha sintética não está neste relatório nem em logs do app.

## Limites explícitos

- Falta de espaço é testada por erro de I/O injetado; não se enche o armazenamento
  físico do leitor. Remoção de arquivo parcial depende da cooperação do provider.
- Cancelamento cooperativo não é prova de limpeza após morte abrupta do processo.
  Nesse caso o recibo não confirma uma exportação incompleta; cache/destino podem
  conter resíduos da tentativa, sem modificação dos backups anteriores.
- Não foram feitos ensaios de acervo volumoso, perda de energia, todos os
  provedores SAF, acessibilidade completa ou restauração/substituição. A
  restauração validada e protegida pertence ao ticket seguinte.
- APK é de desenvolvimento, não release definitiva; nenhum merge, publicação,
  acesso pago à IA ou fechamento da Issue/Spec faz parte desta validação.
