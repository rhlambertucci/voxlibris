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

## Contrato para a restauração seguinte

Esta entrega **não implementa restauração**. O leitor do próximo ticket deve
limitar tamanho/iterações antes de derivar, rejeitar versão incompatível,
autenticar o envelope inteiro **antes de confiar no ZIP/JSON**, validar nomes,
unicidade, limites de expansão, inventário, SHA-256, schema, relações e tipos.
Senha errada, adulteração ou truncamento não podem modificar o acervo atual.
Após resumo e confirmação, restaurar sem fusão, preservando cópia atual e dados
locais excluídos (credenciais, vozes e arquivos), reaproveitando documentos apenas
com identidade segura. `included=false` nunca significa arquivo disponível;
nenhuma referência de áudio desta cópia autoriza reprodução de mídia ausente.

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

Condições e parâmetros medidos estão em `docs/qa/issue-43-backup.md`.
