# Ensaio SIWC no S24 FE — descartável

Ticket: [Validar acesso OpenAI pelo VoxLibris no S24 FE](https://github.com/rhlambertucci/voxlibris/issues/20). Branch `prototype/openai-s24fe`, isolada a partir de `5e611c84b558f574c52eafcaf71c68cb60954b7f`. Sem PR ou merge.

**Estado:** dublês aprovados; registro próprio, login, catálogo, pedido sintético único, renovação e revogação exercitados. Sessão encerrada e tokens apagados. Resultado e limites aprovados pelo leitor; encerramento autorizado nesta sessão. Ver [RESULTS.md](RESULTS.md) para evidências, fontes e limites.

## Artefatos

- `demo.html`: modelo puro de estados em memória, para abrir por duplo clique. Botões livres e cinco percursos guiados. Não acessa rede nem comprova ciclo de vida Android.
- `MainActivity.java`: tela de dublês, callback loopback e marcador de armazenamento fictício. Não inserir credenciais nessa tela.
- `RealActivity.java`: protocolo real em tela separada. Registro próprio, PKCE/state/nonce, ID token RS256/JWKS, cofre cifrado, catálogo, modelo explicitamente selecionado, pedido único, renovação manual e revogação. Sem bibliotecas externas, OpenCode ou DevKit incorporados.
- `AndroidManifest.xml` e `res/xml/`: pacote exclusivo, sem backup declarado e com exclusões de transferência/backup. O cofre fica em noBackupFilesDir. Exclusão declarada não substitui teste de restauração/transferência.

Bancada em Java não altera a decisão Kotlin/Compose de produção. Código descartável não é SDK nem arquitetura pronta para integrar.

## Construir e instalar

Windows PowerShell, JDK 17 no PATH, SDK em `%LOCALAPPDATA%/Android/Sdk`, plataforma 36, build-tools 36.0.0 e chave Android debug local padrão já existente. Sem instalação de dependências ou chave privada no repositório.

```powershell
powershell -ExecutionPolicy Bypass -File prototypes/openai-s24fe/build.ps1
$labAdb = "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
& $labAdb devices -l
# Usar o aparelho explicitamente escolhido; nunca instalar indiscriminadamente.
& $labAdb -s SERIAL install -r prototypes/openai-s24fe/build/voxlibris-siwc-lab.apk
& $labAdb -s SERIAL shell am start -n org.voxlibris.siwclab/.MainActivity
```

Versão executada: 0.4-resume-exchange, package `org.voxlibris.siwclab`. APK em `build/`, ignorado pelo Git; hash no relatório. A assinatura é debug, sem distribuição de produção. Não substitui os outros protótipos do projeto.

## Dublês

1. Abrir navegador simulado, conceder ficticiamente e voltar ao app: uma troca fictícia e listener fechado. Retorno repetido não deve produzir outra troca.
2. Repetir com recusa, state incorreto, client ID divergente na reautorização e código expirado. Conferir contador/registro. Uma conexão anterior permanece separada de nova tentativa recusada.
3. Abrir tentativa, voltar sem concluir e recriar Activity; comparar com force-stop/reabertura, que deve descartar a tentativa antiga. Rotação física e recriação por botão são provas distintas.
4. Cancelar ou expirar a tentativa: listener fechado. O botão de expiração não comprova relógio real de timeout. A tela fictícia usa 120 s.
5. Guardar/renovar marcador fictício e simular falhas de resposta. Esses botões não exercitam OAuth refresh, JWT ou HTTP/SSE reais.

O verificador da tela real também tem botão OIDC sem rede: assinatura fictícia válida e alterações em issuer/audience/subject/nonce/expiração/assinatura. Publicar só resultados sanitizados.

## Login real e ciclo de vida

Somente mediante autorização humana específica. A rodada atual já foi autorizada e concluída; isso não é autorização permanente para novos ensaios.

- Abrir a tela real não conecta. Continue with ChatGPT inicia registro/login. Usar VoxLibris como nome real, host próprio da instalação e registro emitido pelo serviço, sem identificadores de outros clientes.
- O callback é `http://127.0.0.1:<porta>/auth/callback`. Validar state, recusa, client ID e código; conservar client ID antes de tentar a troca. Não aceitar callback duplicado como nova troca.
- Aguardar até 10 minutos pelo navegador. Ao ver retorno recebido, voltar à **tela real** pelo seletor de aplicativos, sem remover o app dos recentes. A troca continua automaticamente após a retomada; há botão manual alternativo. A tentativa fica em memória e é descartada na morte do processo.
- Não fazer a troca no listener enquanto o navegador está visível: no aparelho, após algum tempo no fundo, o Android bloqueou a rede e causou UnknownHostException. A correção e sua reprodução estão no relatório. Não alterar configurações do telefone para contornar o bloqueio.
- Manter o app visível durante operações de rede. Não inspecionar/capturar o navegador durante autenticação. Operar somente o estado sanitizado do protótipo depois do retorno. Não puxar cofre ou backup pelo ADB.

O diagnóstico público de 20 s no fundo usa grant inválido sem client ID/código/token e a mesma fila de conclusão. É ferramenta da bancada, não inferência ou comprovação OAuth. Os botões de diagnóstico não devem integrar produção. A primeira conferência automática da versão 0.4 foi interrompida por remove task; a comprovação posterior veio do fluxo real.

## Pedido único e restrição de cobrança

O leitor autorizou GPT-6-Luna e o texto `Responda somente: Ensaio VoxLibris concluído.`, após confirmar créditos para apps desativados no ChatGPT. O pedido já foi realizado. Não repetir, trocar de modelo, apagar a guarda ou enviar dados reais silenciosamente.

Em nova rodada, antes de qualquer envio, confirmar em ChatGPT > Configurações > Uso que o controle de créditos para apps após esgotar a franquia está desativado. [Controle documentado](https://learn.chatgpt.com/docs/sign-in-with-chatgpt). Ausência de fallback no APK não prova a política da conta. Parar em cobrança adicional ou condição incompatível.

O usuário deve escolher o modelo do catálogo autenticado e revisar o diálogo com o texto exato. Payload: input em array, store:false e stream:true; sem livros, perfil, histórico, ferramentas ou anexos. Não usar campos não suportados pela preview, inclusive max_output_tokens; não há teto garantido de saída. Sem retries de aplicação.

O marcador cifrado impede segundo pedido nesta instalação mesmo após reinício/falha e é conservado na saída. Ele é gravado antes da rede: uma falha anterior ao envio também obriga parar e reavaliar. Só response.completed comprova conclusão; falha/incomplete/interrupção preserva o resultado anterior. Cancelar/desconectar localmente não certifica cancelamento ou cobrança no servidor.

## Credenciais, renovação e saída

Cofre AES-GCM com AndroidKeyStore e AtomicFile. Identidade/tokens/grants/expiração são guardados juntos. Operações serializadas; refresh manual pode conservar a resposta rotacionada cifrada enquanto aguarda validação, sem repetir refresh consumido. Nunca registrar tokens, auth codes, client/host/account IDs reais em logs, repositório ou relatório.

Renovar não inicia inferência. Sair tenta revogar a sessão renovável com endpoint do discovery; depois apaga tokens locais. Se a revogação não for confirmada, mostrar essa incerteza e orientar desconectar nas configurações do ChatGPT. Registro do cliente/host e trava de pedido não são apagados como se fossem tokens. Estado final desta rodada: revogação confirmada e sem credencial local.

store:false não prova ZDR nem ausência de treinamento. Política aplicável a dados reais, qualidade literária, veracidade bibliográfica, backup/transferência, consumo semanal e distribuição ampla não foram aprovados por este ensaio. Encaminhar pendências à consolidação; não criar implementação de produção ou fechar o ticket sem aprovação humana.