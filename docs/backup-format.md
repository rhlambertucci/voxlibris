# Backup protegido — formato 1 (#43)

## Uso e escopo

Em **Perfil → Backup com senha**, revise o conteúdo, mantenha documentos ligados
(padrão) ou escolha a cópia menor, informe/confirme uma senha de pelo menos oito
caracteres e escolha o destino pelo seletor Android. Não há recuperação da senha.
Guardar a única cópia no próprio aparelho não protege contra sua perda.

`Backups` é a fronteira pública de exportação e do lembrete; `BackupSource` delimita
a captura, `BackupReceipt` o último estado exportado e `BackupDestination` um
**documento novo e exclusivo desta tentativa**, nunca um backup anterior.
O aplicativo usa `ACTION_CREATE_DOCUMENT`, não abre backups antigos para escrita.
Nenhuma permissão de armazenamento adicional é necessária.

`RoomBackupSource` produz um snapshot lógico em uma transação Room, sem copiar um
banco aberto ou depender de checkpoint de WAL. O JSON contém todos os dados das
23 tabelas explicitamente listadas em `RoomBackupSource.TABLES`: acervo/capas,
apresentação, bibliotecas/relações, avaliações, leituras/releituras, perfil e
recusas, contextos, conversas/análises, limite de geração, listas/evidências/estados,
bloqueios, identidades de documentos, pontos e preferências do leitor/áudio.
Ao acrescentar dados persistentes ao produto, revisar essa lista e o formato.

Credenciais (no armazenamento protegido separado), modelos/vozes, áudio e
temporários não são percorridos. `pending_file_removals` é manutenção local, não
conteúdo restaurável. Preparações mantêm identidade, seleção e configuração, mas
são exportadas pausadas, com progresso de geração reiniciado e mensagem para
regenerar. `prepared_segments` é vazio; `reader_points.mediaId` e `mediaOffsetMs`
são esvaziados/zerados, preservando o ponto textual confirmado. Nenhum pack de
áudio ausente é anunciado como disponível. Não se alteram essas linhas na origem.

Documentos referenciados são copiados para o staging privado, deduplicados pelo
caminho de conteúdo e conferidos contra SHA-256 e tamanho registrados antes da
cifragem. Ausência é explícita no manifesto, inclusive na opção com documentos;
o resultado avisa quantos arquivos faltavam. Documento divergente impede a cópia
com documentos. A opção sem documentos ainda permite proteger os registros, sem
prometer que os arquivos estão presentes. Arquivos órfãos não são incluídos.

## Envelope binário

Todos os inteiros são de 32 bits, big-endian. Não há serialização Java de objetos.

| Offset | Tamanho | Valor |
| --- | --- | --- |
| 0 | 8 | ASCII `VXLBAK01` |
| 8 | 4 | versão do envelope: `1` |
| 12 | 4 | iterações PBKDF2 |
| 16 | 32 | salt aleatório independente |
| 48 | 12 | nonce GCM aleatório independente |
| 60 | restante | ZIP cifrado, seguido da tag GCM de 16 bytes |

Senha → JCA `PBKDF2WithHmacSHA256`, chave de 256 bits →
`AES/GCM/NoPadding`, tag de 128 bits. Os **60 bytes integrais do cabeçalho** são
AAD. Salt e nonce vêm de `SecureRandom` a cada tentativa. Não há senha, chave,
conteúdo pessoal ou nome de livro no cabeçalho. Não há implementação própria de
primitiva criptográfica ou dependência criptográfica nova.

A implementação concreta é a JCA/JCE da plataforma. As APIs e a recomendação de
AES-GCM foram conferidas em 28/10/2026 nas fontes primárias:

- Android: https://developer.android.com/privacy-and-security/cryptography
- JCA Cipher: https://docs.oracle.com/en/java/javase/17/docs/api/java.base/javax/crypto/Cipher.html
- JCA PBEKeySpec: https://docs.oracle.com/en/java/javase/17/docs/api/java.base/javax/crypto/spec/PBEKeySpec.html

Cada tentativa mede 100.000 iterações e estima custo alvo de 750 ms, limitado a
600.000–3.000.000 iterações. O custo real da derivação final, parâmetros e provider
ficam no manifesto e no resultado visível; não se promete tempo fixo. O buffer da
senha e os bytes derivados são limpos nos caminhos de saída; a senha não é salva
em preferências, estado restaurável, arquivos ou logs. Strings transitórias de UI
e objetos internos da JVM não permitem promessa de apagamento físico da memória.

## Conteúdo autenticado

O ZIP contém:

- `records.json`: objeto UTF-8; `_schema` registra versão Room (atual: 13), e cada
  `_settings.localVoice` preserva a preferência da voz selecionada (sem recursos
  binários). Cada tabela é um array de linhas, mantendo nomes e tipos de coluna. Inteiros são
  emitidos sem conversão a double; NULL permanece null; BLOB é `{"base64":"…"}`.
- `documents/<sha256>.epub` ou `.pdf`: somente arquivos efetivamente incluídos.
- `manifest.properties`: Java Properties (escapes Unicode padrão), versão,
  schema, instante, algoritmos, parâmetros, provider, tempo da derivação,
  conteúdo solicitado e exclusões. `entry.count` e `entry.N.{path,bytes,sha256}`
  inventariam cada arquivo de conteúdo. `document.count` e
  `document.N.{bookId,path,included}` relacionam **todos** os documentos
  referenciados, distinguindo conteúdo disponível da simples identidade.

O próprio manifesto está autenticado pelo GCM, não contém seu próprio hash e não
é uma prova independente da autenticação. A integridade é do conteúdo, não da
ordem ou dos metadados ZIP. Não se deve procurar documentos fora do inventário.

## Publicação, falhas e lembrete

A cópia completa é preparada/cifrada em cache privado antes de escrever no
documento novo. Falha de captura, derivação, escrita, falta de espaço ou
cancelamento não escreve na origem nem em backups anteriores. O documento novo
é removido em melhor esforço; um provider que negar exclusão pode deixar um
arquivo parcial, que não é um backup válido. O staging desta tentativa é removido
ao sair. Interrupção abrupta do processo pode deixar staging privado no cache e
destino parcial; isso não confirma uma exportação nem habilita retomada automática.

Somente após fechar a escrita com sucesso é gravado um recibo `AtomicFile` em
`noBackupFilesDir`. Ele contém apenas o fingerprint do snapshot capturado, não a
senha nem o URI. A comparação inclui registros normalizados, disponibilidade e
hash real dos documentos; alterações posteriores continuam pendentes. A seleção
sem documentos não altera esse fingerprint: a interface fala em **registros
exportados**, e o resultado/manifesto deixam clara a ausência de documentos.
Reabrir Perfil, mudanças Room e alterações da seleção de voz observadas no
diretório de configurações atualizam o lembrete; durante verificação falha,
não se afirma que os dados estão exportados. Progresso exclusivamente de áudio
regenerável não representa mudança nos registros mínimos do backup.

## Restauração protegida (#44)

Em **Perfil → Restaurar backup**, escolha uma cópia para leitura, informe a senha
e use **Inspecionar backup sem substituir**. O aplicativo apresenta quantidade de
livros, documentos disponíveis e documentos ausentes. **Manter dados atuais**
descarta a inspeção; somente **Substituir todos os registros** autoriza a troca.
O seletor abre o backup apenas para leitura. Não há fusão nem escrita em backups
anteriores. Os avisos indicam reimportação pelo Acervo, autenticação em Perfil e
obtenção de vozes offline em aparelho novo; áudio preparado precisa ser regenerado.

`Restores.inspect`, `confirm` e `discard` são os casos de uso públicos. Uma
confirmação pertence à instância que produziu a inspeção, não pode ser repetida e
é invalidada se a revisão atual tiver mudado. A senha é limpa também nos caminhos
de falha e cancelamento. A interface não salva senha nem URI em estado persistente.

### Autenticação e limites

A entrada é copiada para staging privado antes da derivação, sem teto fixo de
tamanho para o contêiner, documentos individuais ou total extraído. A cópia,
a escrita do ZIP autenticado e a extração verificam `usableSpace` antes de gravar;
falta de espaço ou erro de I/O interrompe a inspeção sem substituir dados.
É necessário espaço também para o banco temporário, a publicação e a cópia
preventiva; falha nessas etapas impede ou reverte a transação. Providers JCA podem
reter conteúdo até verificar a tag, portanto memória e espaço disponíveis ainda
condicionam a operação; não há promessa de capacidade ilimitada.
Cabeçalho e parâmetros devem corresponder ao formato 1 e a 600.000–3.000.000
iterações. O GCM precisa autenticar todo o conteúdo antes de abrir o ZIP ou
interpretar JSON. Permanecem os limites estruturais: `records.json`, 64 MiB;
manifesto, 4 MiB; inventário, 20.000 documentos; registros, 200.000 linhas.

São rejeitados caminhos não permitidos, entradas e chaves duplicadas, inventário
divergente, arquivos ausentes/extras, hashes ou tamanhos diferentes e schema Room
diferente do atual (13). Um banco Room temporário recebe exatamente os 23 conjuntos
exportados, com tipos e colunas completos, chaves primárias e estrangeiras,
invariantes de domínio e decodificação dos campos compostos. Não se migram cópias
incompatíveis por tentativa. EPUB incluído passa pelo leitor Readium/índice do
produto; PDF passa pelo parser PDF do Android. Falha impede a confirmação.

### Publicação e recuperação

Antes de apagar registros, uma transação Room confere novamente a revisão e
preserva snapshot lógico e documentos atuais em
`noBackupFilesDir/restore-recovery/before-restore-*`. Arquivos e diretórios são
sincronizados; `READY` distingue uma cópia preparada de uma tentativa incompleta.
Essas cópias são privadas e não cifradas, não substituem a exportação com senha e
não protegem contra a perda do aparelho. Não há exclusão automática de cópias
anteriores. Falha ao prepará-las impede a substituição.

A proteção é interna à tentativa de substituição, não um histórico de versões
ou recurso de rollback manual. `recovery.properties` conserva schema, hash do JSON
e inventário da cópia preventiva. Se a troca falhar antes do commit, o SQLite
recupera automaticamente os registros anteriores por rollback; documentos antigos
permanecem intactos e a preferência de voz é reconciliada pelo diário descrito
adiante, inclusive na reabertura. Não se reaplica um snapshot antigo sobre uma
transação confirmada. A UI oferece apenas inspeção do backup escolhido, resumo,
cancelamento e confirmação; não há controles de histórico ou restauração manual
das cópias preventivas.

Documentos incluídos são copiados, novamente verificados e publicados com nomes
imutáveis por SHA-256 antes do commit. Arquivos existentes só são reaproveitados
se hash e tamanho corresponderem; um arquivo divergente no caminho de publicação
impede a troca, em vez de ser sobrescrito. Outros arquivos nunca são removidos.
Uma falha pode deixar uma nova cópia imutável sem referência, mas não uma referência
confirmada a uma cópia parcial. Os bytes de credenciais, modelos/vozes e áudio
local ficam fora da substituição. `included=false` só é disponível se houver
documento local com identidade verificada. A ausência é informada no resumo.

A troca dos registros acontece numa única transação, sem fusão, incluindo limpeza
das referências de áudio e da fila antiga de remoções. Nenhum segmento de áudio do
backup é aceito. Pontos textuais e identidades são preservados; seleções de preparo
seguem a normalização exportada, pausadas no início do intervalo para regeneração.
Arquivos antigos de áudio ficam no disco, mas não recebem referências restauradas.

A preferência `_settings.localVoice` também é restaurada, sem alterar recursos
binários. `settings/restore-publication`, escrito por `AtomicFile` antes de mudar a
preferência, guarda identificador da tentativa, banco e valores anterior/novo.
A tabela transitória `restore_publication`, fora dos conjuntos exportados e sem
mudança do schema Room, grava a mesma tentativa **na transação de substituição**.
Na reabertura por `CatalogDatabase.open`, um callback recupera a preferência nova
se o marcador foi confirmado, ou a anterior se o SQLite reverteu a transação.
A recuperação adquire a transação de escrita antes de decidir, inclusive entre
instâncias Room, e termina antes de expor o banco aos casos de uso. Antes de
remover o diário, um checkpoint WAL completo confirma a sincronização do commit;
se houver impedimento, o diário e o marcador continuam disponíveis para retomar.
O token lido antes do checkpoint é conferido sob a transação de escrita; se mudou,
a recuperação reinicia, sem apagar um diário novo com checkpoint de outra tentativa.
Publicação, recuperação e gravações comuns da seleção compartilham uma trava por
arquivo. Enquanto houver diário pendente, uma nova seleção é recusada com pedido
de reabertura; não se aceita uma escolha que a recuperação posterior descartaria.
Não se sobrescreve um diário ainda pendente com outra restauração. Se faltar
espaço para recuperar uma configuração, o diário é preservado para nova tentativa
após liberar espaço. A limpeza posterior ao commit é retomável e não transforma
uma restauração confirmada em falha parcial. A interface bloqueia outras ações
durante a publicação; não oferece cancelamento depois da confirmação.

As garantias de recuperação dependem de transação SQLite, rename atômico e sync
no armazenamento privado Android. Testes com exceções não simulam todas as falhas
possíveis de hardware ou corrupção do sistema de arquivos.

## Verificação

- JVM: `BackupsTest` exercita exportação por caso de uso, seleção, inventário,
  derivação, aleatoriedade, falhas/cancelamento, limpeza e alterações durante a
  publicação. A inspeção independente usa JCA para validar autenticação, senha
  errada, adulteração e truncamento; não é uma API de restauração do produto.
- Android: `BackupPersistenceTest` exporta Room reaberto e EPUB real com/sem
  documentos, inspeciona o conteúdo, hashes, exclusões, referências sanitizadas,
  preservação da origem e falha de publicação. Usa banco/diretórios isolados e
  sentinelas de credenciais/vozes/áudio fora do conjunto permitido.
- Android UI: `BackupUiTest` verifica padrão dos documentos, opção menor, avisos e
  confirmação de senha antes do seletor. Não substitui aceite humano do seletor,
  acessibilidade ou volumes grandes. Falta de espaço é injetada como erro de I/O;
  não se lota fisicamente o telefone do usuário.

- JVM: `RestoresTest` usa `Restores` com fronteira de persistência substituída e
  contêineres autenticados independentes para confirmação, descarte, senha errada,
  adulteração, truncamento, parâmetros incompatíveis, inventário, hashes, caminhos
  inseguros, cancelamento e revisão divergente. Uma exportação de produção com dois
  documentos sintéticos de 129 MiB testa a extração acima dos antigos tetos por
  documento e agregado. Uma entrada inválida acima de 128 MiB ainda é
  recusada por formato, não pelo tamanho. Não comprova parsing EPUB/PDF nem
  atomicidade Room.
- Android: `RestorePersistenceTest` cobre banco e arquivos reais, reabertura,
  falha de troca, diário da voz antes/depois do commit, documentos com/sem inclusão,
  aparelho novo, reutilização local, conjuntos de domínio e conteúdo inválido.
- Android UI: `RestoreUiTest` cobre resumo, cancelamento e confirmação explícita
  usando o caso de uso real sobre banco e diretórios isolados.

Estado de execução e roteiro físico da restauração: `docs/qa/issue-44-restore.md`.

Condições e parâmetros medidos estão em `docs/qa/issue-43-backup.md`.
