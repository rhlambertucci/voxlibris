# #45 — assinatura e atualização: registro de 29/10/2026

## Estado de aceite

**Parcial: infraestrutura validada, distribuição e aceite físico não autorizados.**

- Base aprovada: `25368a54f09113dfe27d7e5c8ae6137016dcd007` (`master`).
- Worktree: `VoxLibris-issue-45`, branch `feat/45-atualizacao-assinada`.
- Contratos aprovados pelo leitor: geração/verificação do APK; casos de uso públicos
  de backup/restauração com Room/arquivos reais; atualização/reinício no S24 FE.
- Nenhuma chave definitiva foi fornecida, gerada ou escolhida nesta execução.
  A identidade de distribuição **ainda precisa ser estabelecida pelo responsável**.
- O acesso a dispositivos da integração está desativado. Nenhum aparelho foi acessado;
  nenhuma instalação, atualização, desinstalação, limpeza ou leitura de dados pessoais
  foi executada. Não se inferiu o estado do telefone a partir de registros anteriores.
- Não foram publicados APK, release, tag ou PR, nem feito merge ou fechamento de issue/spec.

## Evidências automatizadas executadas

Ambiente Windows/PowerShell, JDK 17, Gradle 9.1.0, AGP 9.0.1, SDK 36/build-tools 36.0.0.

1. **Red → green da assinatura:** antes da implementação,
   `test-release-signing.ps1` falhou porque faltava a validação de credenciais.
   Depois, a mesma verificação passou. A regressão ampliada também passou:
   `preReleaseBuild` não aceita credenciais ausentes; configuração parcial, versões
   ausentes/inválidas, caminho de chave dentro do checkout, senha errada, fingerprint
   não confiável e cache de configuração são rejeitados. Senhas de teste não aparecem
   na saída capturada do Gradle. O teste confirma acesso à chave privada confiável.
2. **APKs reais, sem instalação:** `test-release-signing.ps1 -BuildApks` gerou dois
   APKs não depuráveis de `br.com.voxlibris`: `versionCode=1`/`versionName=0.1.0` e
   `versionCode=2`/`versionName=0.1.1`, assinados pela mesma chave descartável.
   `apksigner verify` e a verificação de pacote/certificado/versão passaram;
   fingerprint errado e tentativa de regressão de versão foram rejeitados.
   A chave temporária foi removida. Esses artefatos **não são distribuíveis** e não
   foram instalados sobre dados de leitor. Não existe fingerprint definitivo aprovado.
3. **Compilação e casos de uso:** primeiro, compilação Kotlin de produção e
   instrumentação + `BackupsTest` e `RestoresTest`; depois, execução integral:

   ```powershell
   .\gradlew.bat :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest :app:lintDebug --console=plain
   ```

   Resultado: **139 testes em 22 classes; zero falhas, erros ou testes ignorados**.
   Lint: **zero erros e 23 avisos**. A compilação de testes Android não significa
   execução desses testes. Relatórios gerados estão em `app/build/reports/` e
   `app/build/test-results/testDebugUnitTest/` (não versionados).
4. **Room/arquivos e interrupção:** `BackupPersistenceTest`, `RestorePersistenceTest`
   e `ProcessPersistenceTest` existentes foram compilados, **não executados nesta
   sessão**. Não se reutilizou resultado histórico como comprovação da #45.
   O esquema permanece 13, sem alteração nem fallback destrutivo neste diff.

## Auditoria de dependências e segredos

- Inventário da árvore **resolvida de release**, gerado por
  `:app:writeReleaseDependencyInventory`: 166 coordenadas Maven. SHA-256 do JSON
  após a correção: `6dc3a302902ef01a2c0cacd2a24b49c0f8f29e553e302d4b411f280729adf24a`.
  Arquivo reproduzível: `app/build/reports/release/runtime-dependencies.json`.
- Primeira consulta OSV dessas coordenadas e de `npm/pdfjs-dist@6.4.299`:
  **um advisory**, `GHSA-xxph-c9ww-hj94`/`CVE-2026-102554`, na dependência transitiva
  `com.google.guava:guava:33.3.1-android`. O advisory trata de alocação de memória
  sem limite na desserialização nativa de coleções; não foi localizada utilização
  de `ObjectInputStream`/`readObject` no código de produção do app. Mesmo assim,
  o defeito foi removido da dependência usada, sem depender dessa avaliação de alcance.
- Aplicada constraint de `guava:33.7.2-android`, versão corrigida publicada no Maven
  Central. O inventário resolvido confirmou a substituição. Nova consulta OSV:
  **167 resultados, nenhum advisory retornado**, em 29/10/2026.
- Também consultados no OSV os commits fixados de Sherpa
  `5f3dcc1dce87e8a6d16887d516bb35aaca4c23eb` e eSpeak NG
  `f6fed6c58b5e0998b8e68c6610125e2d07d595a7`: nenhum advisory retornado.
  Isso não equivale a inventariar cada biblioteca nativa/wasm embarcada no AAR/PDF.js
  nem a comprovar ausência de vulnerabilidades. Ferramentas, sistema/WebView,
  componentes nativos e modelos exigem revisão contínua antes da distribuição.
- **Gitleaks 8.30.1**, binário oficial cujo ZIP foi conferido contra o SHA-256
  publicado: varredura de exportação limpa do index, incluindo a implementação,
  sem arquivos locais/ignorados: **zero achados**. A varredura inicial do diretório
  de trabalho esbarrou em locks do Gradle e não foi usada como evidência integral.
- Varredura adicional do histórico Git disponível (`--all`): **101 commits**,
  quatro detecções `generic-api-key` no commit histórico
  `34c7d0637b7937f29f4ddbbe497e3280a8268d8f`. Inspeção sem divulgar valores confirmou
  hashes SHA-256 de `tokens.txt` nos manifestos `tts_inputs` do protótipo
  `reader-integration` (dois `inputs.json` e dois manifestos de áudio): falsos positivos,
  não credenciais. Nenhuma alteração em protótipos, supressão do scanner ou reescrita
  do histórico foi feita. Relatórios locais usam redação integral de valores.
- Scanner e catálogo não são prova universal. Nenhuma chave privada, senha definitiva
  ou credencial foi incluída no repositório ou no backup; a assinatura é lida apenas
  do ambiente de build e o backup do leitor continua baseado em allowlist.

Fontes primárias consultadas nesta execução: API OSV `querybatch`/`query` e
`vulns/GHSA-xxph-c9ww-hj94` (com referências ao advisory e à release `v33.7.2`
do Google Guava); metadata do Maven Central; release oficial `v8.30.1`/checksums
do Gitleaks. A versão corrigida foi confirmada na resolução do Gradle, não inferida
apenas da declaração da constraint.

## Pendências explícitas no S24 FE Android 16

**Todos os itens seguintes estão NÃO EXECUTADOS nesta sessão**:

- Registrar build Android, identidade/certificado/versionCode já instalados e espaço.
- Estabelecer/proteger a chave definitiva e validar sua cópia de recuperação.
- Criar dados sintéticos e exportar/inspecionar backup protegido antes de atualizar.
- Instalar inicial e atualizar sem desinstalar, mesma assinatura e versão crescente.
- Conferir acervo, relações, avaliações, histórico, perfil/recusas/conversas/listas,
  configurações, documentos/pontos e recursos locais após atualização e reinício.
- Ensaiar restauração com/sem documentos, falha/interrupção e reabertura coerente;
  executar testes Room/arquivos reais em bancada isolada sem afetar o acervo pessoal.
- Registrar hashes/versões dos APKs definitivos, evidências sanitizadas e aceite humano.

Procedimento seguro e limites de recuperação: [../RELEASE.md](../RELEASE.md).
Não usar downgrade, desinstalação ou limpeza como correção automática. Esta evidência
não conclui os critérios físicos da #45 nem autoriza fechar a spec #24.
