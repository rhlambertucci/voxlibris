# Acesso Google Gemini (AI Studio) — Issue #84

Implementação no aplicativo de produção da [Issue #84](https://github.com/rhlambertucci/voxlibris/issues/84), acrescentando suporte oficial ao **Google Gemini** convivendo com o **ChatGPT (SIWC)** descrito em [SIWC.md](SIWC.md).

## Rota oficial adotada e por quê

- O piloto oficial de OAuth da Google para assinaturas é restrito ao plano **Google AI Ultra** e limitado a 7 agentes de código parceiros; não existe OAuth aberto para apps Android terceiros pessoais consumirem diretamente a cota web da assinatura.
- Ferramentas desktop como o T3 Code comunicam por JSON-RPC com o binário `antigravity-acp` (`agy acp`), disponível apenas para Windows, macOS e Linux, e os Termos do Google Antigravity proíbem extrair ou reutilizar tokens OAuth fora desse runtime.
- A rota oficial, 100% nativa no Android e independente de computador/backend é a **Gemini Developer API** (`https://generativelanguage.googleapis.com/v1beta`) com chave pessoal do **Google AI Studio (BYOK)**. Assinantes **Google AI Pro** (US$ 10/mês) e **Google AI Ultra** (US$ 40–100/mês) recebem créditos mensais resgatáveis no Google AI Studio (requer pré-pago mínimo de US$ 5, consumindo os créditos promocionais antes do saldo), e o **Free Tier** também é aceito nos modelos elegíveis.

## Comportamento e coexistência com SIWC

- Em **Perfil → Conexão para IA**, um seletor explícito define o provedor ativo entre **ChatGPT (SIWC)** (padrão) e **Google Gemini (AI Studio)**.
- O seletor fica persistido fora do banco Room e fora dos backups (`noBackupFilesDir/ai-provider/active`).
- Não há troca automática ou fallback entre provedores nem entre modelos em caso de falha, indisponibilidade, cota excedida ou ausência de chave.
- Modelos disponíveis no seletor: `gemini-4-hydrogen` (padrão, elegível ao Free Tier e créditos Pro/Ultra), `gemini-4-neon` (Paid Tier / créditos Pro/Ultra), `gemini-4-carbon` (Paid Tier / créditos Pro/Ultra) e `gemini-3.8-flash` (rápido, elegível ao Free Tier e créditos Pro/Ultra).
- Salvar chave, trocar modelo ou usar **Testar chave (sem inferência)** (`GET /v1beta/models/<id>`) não envia dados do acervo/perfil nem executa inferência.
- Conversas, análises e recomendações continuam exigindo prévia revisável e autorização explícita por pedido, mostrando o destino ativo exato (`OpenAI via seu acesso SIWC · GPT-6-Luna` ou `Google Gemini API (AI Studio) · <modelo>`). Se o provedor ou modelo mudar após a prévia, a prévia anterior é descartada antes do envio.

## Proteção de credenciais e privacidade

- A chave e as preferências do Gemini são cifradas com AES-256-GCM usando chave não exportável no `AndroidKeyStore`, AAD vinculada ao alias e gravação com `AtomicFile` em `noBackupFilesDir/gemini/credentials-v1`, fora do Room (`version = 13`) e excluídas de backups/transferências (`allowBackup=false`, `data_extraction_rules.xml`, `RoomBackupSource.TABLES`).
- O campo de digitação da chave usa apenas `remember` transitório em memória (nunca `rememberSaveable`), com máscara de exibição (`…XXXX`) após salvar.
- A chave é enviada exclusivamente no cabeçalho `x-goog-api-key` (nunca na URL/query string), sem seguir redirecionamentos e sem logs de credenciais ou payloads pessoais.
- **Privacidade por modalidade:** a Google informa que solicitações no Free Tier da Gemini Developer API podem ser usadas para melhorar seus produtos; no Paid Tier (incluindo uso com créditos mensais do Google AI Pro/Ultra), os dados da API não são usados para treinar modelos conforme os termos da Google. Apagar a chave local não revoga a chave no Google AI Studio nem apaga pedidos anteriores.

## Verificação e limites

- **JVM (`GeminiAccessTest`):** carga offline, validação local de formato da chave, máscara e `toString()` protegido, aviso de faturamento único, seleção de modelo sem rede, verificação com sucesso e todos os `GeminiVerificationProblem`, remoção local (inclusive com cofre indisponível), recuperação de `pendingSave` e serialização com `Mutex`.
- **JVM (`GeminiGenerationTest`):** guarda de ausência de chave, payload mínimo com schema JSON estrito em `GeminiProfileProvider` e `GeminiRecommendationProvider`, descarte de partes `thought: true`, validação de `finishReason == "STOP"`, `promptFeedback.blockReason`, limites de sugestões, tabela de erros HTTP/status/reason (`geminiProblem`), transporte loopback `GoogleGeminiHttp` comprovando chave somente no header `x-goog-api-key` e verificação `GeminiApiKeyVerifier`.
- **JVM (`RoutingAiProvidersTest`):** roteamento estrito para `CHATGPT` vs `GEMINI` sem fallback e persistência atômica de `FileActiveProviderStore`.
- **JVM (`RecommendationViewModelFailureTest`):** orientação de cota/indisponibilidade específica para Google AI Studio e descarte de prévia quando o destino ativo muda.
- **Android (`GeminiCredentialsTest`):** `AndroidGeminiCredentialStore` real com `AndroidKeyStore` e `noBackupFilesDir` (cifragem, chave não exportável, reabertura, rejeição de adulteração e `erase()`).

Nenhum uso de chave real, faturamento ou aceite físico em aparelho foi executado nesta implementação.

## Aceite no S24 FE Android 16 — pendente

1. Sem chave salva e em modo avião, alternar entre **ChatGPT (SIWC)** e **Google Gemini (AI Studio)** em **Perfil → Conexão para IA**; confirmar que o acervo, leitura e perfil local funcionam normalmente e nenhuma rede é acionada.
2. No painel Gemini, informar uma chave de teste/pessoal do Google AI Studio; confirmar máscara (`…XXXX`), limpeza do campo de texto, diálogo informativo único de créditos/privacidade e persistência após encerrar/reabrir o app.
3. Alternar entre `Gemini 4 Hydrogen`, `Gemini 4 Neon`, `Gemini 4 Carbon` e `Gemini 3.8 Flash`; executar **Testar chave (sem inferência)** e conferir mensagens para chave válida, chave inválida, modelo restrito a Paid Tier (quando usando chave Free Tier) e falta de internet.
4. Com Gemini selecionado, abrir **Conversas e interpretações da IA** e **Descobrir**, preparar um envio e conferir que a prévia exibe `Destino: Google Gemini API (AI Studio) · <modelo>` antes da autorização; voltar, trocar o provedor ativo para ChatGPT (ou trocar o modelo) e conferir que nenhuma prévia obsoleta permanece válida e o destino atualiza corretamente.
5. Repetir com envio explicitamente autorizado (perfil fictício inicial ou dados autorizados), conferindo resposta, confirmação bibliográfica em Open Library/Wikidata e erro de cota/indisponibilidade sem fallback para ChatGPT.
6. Confirmar **Apagar chave local do Gemini** com diálogo de confirmação, verificar preservação do acervo/perfil e exportar um backup para conferir que a chave Gemini e o arquivo de provedor ativo ficam de fora do pacote.
