# Ensaio SIWC no S24 FE — descartável

Ticket: [Validar acesso OpenAI pelo VoxLibris no S24 FE](https://github.com/rhlambertucci/voxlibris/issues/20).

Branch isolada: `prototype/openai-s24fe`, baseada em `5e611c84b558f574c52eafcaf71c68cb60954b7f`. Não integrar nem abrir PR. Nenhum código de outros protótipos foi copiado. Interface nativa simples para uma bancada, sem adoção de arquitetura de produção.

## Etapa simulada aprovada; etapa real preparada, não autorizada

- `demo.html`: modelo de estado independente, em memória, para abrir por duplo clique. Botões livres e cinco percursos guiados. Não é o código Android nem evidência de seu ciclo de vida.
- `MainActivity.java`: bancada de dublês. Listener temporário em `127.0.0.1`, navegador externo e callback `/auth/callback`. Concessão, troca, identidade, nonce, renovação e respostas desta tela são fictícios. Não inserir credenciais nela.
- `RealActivity.java`: preparação executável da etapa real, acessível por botão separado na versão 0.2. Contém protocolo de registro, verificação OIDC RS256/JWKS, cofre cifrado, catálogo, um pedido sintético, renovação manual e revogação. **Ainda sem validação com o serviço. Não acionar login antes da autorização específica na conversa.** Abrir a tela não inicia conexão.
- Keystore: gravação/releitura de um marcador fixo, explicitamente fictício, usando AES-GCM e AtomicFile em `noBackupFilesDir`. O botão de renovação substitui esse marcador; não implementa OAuth refresh. Apagar o marcador não revoga concessão remota.
- A tela de dublês não chama OpenAI. A tela real pode chamar os endpoints oficiais por ações explícitas. Nenhuma delas lê perfil do leitor ou arquivos de livros. O navegador é um aplicativo separado e pode ter seu tráfego habitual.
- Timeout absoluto de 120 segundos. A tentativa vive no processo, sobrevive à recriação de Activity e é descartada na morte do processo. O retorno ao APK é manual pelo seletor de aplicativos; o protótipo não demonstra retorno automático do navegador.

## Construir e instalar

Requer Windows PowerShell, JDK 17 no PATH, Android SDK em `%LOCALAPPDATA%/Android/Sdk`, plataforma 36, build-tools 36.0.0 e a chave Android debug local padrão já existente. Não instala dependências e não cria chave privada no repositório.

```powershell
powershell -ExecutionPolicy Bypass -File prototypes/openai-s24fe/build.ps1
$labAdb = "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
& $labAdb devices -l
# Substituir SERIAL pelo aparelho correto; nunca instalar indiscriminadamente.
& $labAdb -s SERIAL install -r prototypes/openai-s24fe/build/voxlibris-siwc-lab.apk
& $labAdb -s SERIAL shell am start -n org.voxlibris.siwclab/.MainActivity
```

Pacote exclusivo: `org.voxlibris.siwclab`; não substitui os demais protótipos. O APK fica em `build/`, ignorado no Git. Os arquivos de construção podem ser refeitos sem recursos de voz ou livros. Assinatura debug não é distribuição de produção.

## Roteiro no aparelho

1. Abrir navegador simulado, escolher **Conceder (fictício)** e voltar ao app. Esperado: uma troca fictícia, conexão fictícia disponível e listener fechado. Recarregar o callback antigo não deve produzir segunda troca.
2. Recomeçar e escolher **Recusar**; repetir com **Retorno com state incorreto**. Esperado: tentativa encerrada e contador de trocas inalterado. Uma conexão fictícia anterior permanece separada da tentativa recusada.
3. Escolher **Reautorizar cliente simulado já registrado**, depois **Cliente divergente (reautorização)**. Esperado: rejeição e registro anterior preservado.
4. Abrir nova tentativa e escolher **Código expirado**. Esperado: registro fictício conservado antes da troca fracassada; reautorizar em nova tentativa.
5. Abrir tentativa, voltar ao app sem aceitar e recriar a tela ou rotacionar o aparelho. Esperado: tentativa continua pendente enquanto o processo vive. Voltar ao navegador e conceder. Registrar rotação física separadamente do botão de recriação.
6. Abrir tentativa e cancelar; repetir deixando expirar. Esperado: listener fechado; callback antigo sem efeito. O botão de expiração verifica a ação de encerramento; esperar 120 s verifica o relógio real.
7. Abrir tentativa, matar o processo e reabrir. Esperado: tentativa antiga não restaurada. Para comprovação controlada, usar `adb -s SERIAL shell am force-stop org.voxlibris.siwclab`; remoção dos recentes não garante morte do processo.
8. Executar guarda protegida e renovação fictícia. Esperado: cifra/releitura OK, sem inferência. Isso não prova persistência OAuth, rotação real de refresh, proteção por hardware nem restauração de backup.
9. Com dublê conectado, simular resposta completa e falhas 401/403/429, incomplete, stream interrompido e falha após deltas. Esperado: falha explícita e sem repetição automática. Esses botões não exercitam transporte HTTP/SSE real.

O HTML também permite explorar parâmetros duplicados, callback duplicado e revogação simulada. Divergências entre modelos devem ser avaliadas antes de construir a etapa real.

## Portão para a etapa real

A etapa de dublês foi executada no S24 FE e aprovada pelo leitor nesta sessão. A versão 0.1 continua instalada no aparelho; a versão 0.2 foi compilada e conferida sem login no emulador. Agora obter autorização específica para instalar a versão preparada, registro **VoxLibris**, login conduzido pelo leitor e consulta do catálogo. O modelo deve ser escolhido explicitamente a partir do catálogo autorizado da conta, antes de enviar um único pedido sintético. Não antecipar essas ações. Não inspecionar/capturar a tela do navegador durante login real; operar somente o estado sanitizado do app após o retorno.

Texto sintético proposto: `Responda somente: Ensaio VoxLibris concluído.` Sem livros, perfil, ferramentas ou anexos. Requisição proposta: `input` em array, `store:false`, `stream:true`, sem campos não suportados. Nenhum teto de saída garantido, pois `max_output_tokens` é excluído desta preview. Sem retries ou fallback pago. Registrar consumo observável antes/depois e parar em exigência de cobrança adicional ou condição incompatível.

Preparação implementada: PKCE/state/nonce, assinatura RS256/issuer/audience/expiração/nonce e identidade via JWKS, scope concedido, client ID gravado antes da troca, guarda protegida e atômica, operações serializadas, refresh manual com credencial rotacionada cifrada enquanto aguarda validação e revogação usando discovery. O verificador foi exercitado com tokens fictícios assinados no emulador; isso não é auditoria independente ou prova do serviço. A etapa real limita-se a um registro/identidade por instalação. Um callback com state estranho é ignorado até callback válido, cancelamento ou timeout, diferentemente da simulação que encerra ao selecionar essa falha.

Um marcador cifrado impede segundo pedido mesmo após reabrir o processo. O pedido consome essa oportunidade antes da rede; falha anterior ao envio também exige parar e reavaliar, sem reenvio nesta rodada. Refresh e exclusão local não geram inferência; exclusão não confirmada no servidor é mostrada como tal. Timeout local de leitura do pedido: 90 s, sem promessa de limitar cobrança remota ou confirmar cancelamento no servidor. A etapa real não implementa todas as opções de contas do produto SIWC.

Confirmar política aplicável e não presumir ZDR ou ausência de treinamento por `store:false`. O app mostra resultados sanitizados; login e credenciais permanecem no aparelho, fora de APK/logs/Git/backups. Não pedir tokens no chat. Não capturar backups nem puxar arquivos de dados da etapa real pelo ADB.

## Evidência e decisão

Ver [RESULTS.md](RESULTS.md). Este ensaio não está concluído pelo simples build ou por êxito em emulador. Parecer humano, concessão real, consumo, política de dados e limites ainda precisam de registro. Não fechar o ticket nem atualizar o índice de decisões fechadas sem aprovação humana.
