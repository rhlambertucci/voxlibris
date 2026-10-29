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
   A chave temporária foi removida. O Code Review identificou que o APK descartável
   ainda permanecia no caminho canônico; a correção faz o `finally` remover todo o
   diretório `app/build/outputs/apk/release/` depois de iniciado o build de teste,
   inclusive em falha, além dos APKs temporários e da chave. Esses artefatos **não são
   distribuíveis** e não foram instalados sobre dados de leitor. Não existe
   fingerprint definitivo aprovado.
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

### Inventário nativo embarcado: Sherpa, ONNX Runtime e eSpeak

Inspeção local adicional do AAR em cache e do APK descartável residual, antes de sua
limpeza, na correção do Code Review. Não foi necessário acessar dados do aparelho.

- **Proveniência do contêiner:** `com.k2fsa.sherpa:sherpa-onnx:1.12.32@aar`, obtido
  da release oficial `v1.12.32` pelo repositório Ivy restrito do Gradle. SHA-256
  recalculado do AAR: `43450d480eda70de929be82711851e8e91d82ea640f7d2296c1f6526fd792cad`,
  igual ao pin validado por `verifySherpaRelease` em `preBuild`.
- **Inventário físico:** 16 bibliotecas no AAR, quatro para cada ABI `arm64-v8a`,
  `armeabi-v7a`, `x86` e `x86_64`: `libonnxruntime.so`, `libsherpa-onnx-c-api.so`,
  `libsherpa-onnx-cxx-api.so` e `libsherpa-onnx-jni.so`. As mesmas combinações de
  nomes/ABIs foram encontradas em `lib/<abi>/` do APK. Isso é inventário de presença,
  não comparação byte a byte depois do empacotamento/strip do Android.
- **Rastreio das fontes:** Sherpa no commit
  `5f3dcc1dce87e8a6d16887d516bb35aaca4c23eb`; a receita
  `cmake/espeak-ng-for-piper.cmake` e os avisos de `assets/voice-notices/` apontam
  eSpeak NG `f6fed6c58b5e0998b8e68c6610125e2d07d595a7`. eSpeak não aparece como `.so`
  separado no AAR: sua inclusão é rastreada pela receita/avisos do motor, não por
  uma versão Maven própria nem por reconstrução independente do binário.
- **ONNX Runtime:** identificado pelo `.so` e pelos avisos MIT. A versão/revisão
  independente de ONNX Runtime e das demais dependências ligadas estaticamente não
  foi atestada a partir desses binários; não atribuir a elas a versão `1.12.32`
  do Sherpa. Falta SBOM nativo completo/rebuild reproduzível para esse nível de prova.
- **Recursos de voz não embarcados:** o modelo Kokoro 82M v1.0 e os dados de voz/
  eSpeak são obtidos separadamente pelo app; o APK inclui o manifesto
  `assets/voices/kokoro-v1.0.tsv`, não os pesos. O pacote de referência é
  `kokoro-multi-lang-v1_0.tar.bz2`, SHA-256
  `60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4`.
  Esses pins/procedência já estão registrados em [VOICES.md](../VOICES.md);
  o pacote não foi baixado novamente nem validado em dispositivo nesta correção.
- **Outros nativos observados:** o APK também contém `libandroidx.graphics.path.so`
  nas quatro ABIs. A cobertura Maven de AndroidX não equivale a uma análise do código
  nativo dessa biblioteca, nem torna o AAR Sherpa o único componente nativo do app.
- **Cobertura e limites:** as consultas OSV aos dois commits e à coordenada Sherpa
  são as já registradas acima, não novas consultas por cada `.so` ou pacote estático.
  Hash de contêiner comprova identidade com o pin; não comprova correspondência
  fonte/binário nem ausência de vulnerabilidades. Antes de distribuição, completar
  o mapeamento de versões/transitivos nativos e confrontá-lo com advisories upstream.
  As condições GPL do eSpeak e a preparação de fontes correspondentes continuam
  documentadas em `VOICES.md`; este inventário não certifica conformidade de release.

### Inventário web/wasm embarcado: PDF.js

- **Proveniência:** distribuição oficial PDF.js **6.4.299**, pacote
  `pdfjs-6.4.299-dist.zip`, SHA-256 de referência
  `f2245eb7ef3f674c872fe568a177bfec15874f5c034613e55d8e307f93ebd86d`, conforme
  [READING-PDF.md](../READING-PDF.md). Os arquivos ficam em `assets/pdfjs/`, junto
  de `cmaps/`, `standard_fonts/` e licenças. O ZIP não foi baixado novamente nesta
  correção; seus hashes históricos não constituem uma nova validação do fornecedor.
- **Módulos e componentes locais:** `pdf.mjs`, `pdf.worker.mjs`, OpenJPEG
  (`openjpeg.wasm` e fallback JavaScript), JBIG2 (`jbig2.wasm` e fallback JavaScript),
  qcms (`qcms_bg.wasm`) e QuickJS (`quickjs-eval.js`/`quickjs-eval.wasm`). Os nomes
  são inventário dos recursos distribuídos, não identificação de versões próprias
  desses projetos dentro do bundle PDF.js. Não inferir versões a partir de `6.4.299`.
- **Hashes locais recalculados:** os dois módulos coincidem com os pins já registrados
  em `READING-PDF.md`. Os demais hashes abaixo identificam os bytes locais desta
  inspeção; não foram comparados a hashes independentes por componente publicados
  pelos fornecedores e não substituem consulta de vulnerabilidades.

| Arquivo em `assets/pdfjs/` | SHA-256 local |
| --- | --- |
| `pdf.mjs` | `3ab3d2fee1200547309d5f5e4116066a1ccb6277451b9533aebe618530eb62ca` |
| `pdf.worker.mjs` | `07ceb740d746e5d9012fcf9f27d5c7dea09f7d2f5e74f5c8109e5787551a2333` |
| `wasm/openjpeg.wasm` | `95e5002597af0824004aa57b1900fe019715db389e37640b1e58395e42f00cc5` |
| `wasm/openjpeg_nowasm_fallback.js` | `9047b34b6bc142d85e4b0aa1b08b0b9baad4c6f8b7ac87641b9e8f90eb6fd23e` |
| `wasm/jbig2.wasm` | `466f45c2a61a698152fb5400c27e56ff2ceb73dcb71fde3fc366a502308eaab0` |
| `wasm/jbig2_nowasm_fallback.js` | `68686ced624a48c42f84cdaa482ec44b72b0de4dc84a0df903af1fb7b45b5d9a` |
| `wasm/qcms_bg.wasm` | `663d86126d5f5fcb1c61490f94353e2a8375660b8c5498ab3ebab5a34b08800e` |
| `wasm/quickjs-eval.js` | `fe7930418e869791ce892567dbd0bc4698152b7e550b5cefa553992c56ddc325` |
| `wasm/quickjs-eval.wasm` | `7bcacc9f22cacf7e9b23866d2a6d1639693d40c7f144e41b7c69ed37ba9cbe8f` |

- **Avisos e limites de licenciamento:** a licença principal fica em
  `assets/licenses/pdfjs-6.4.299.txt`; `wasm/LICENSE_*` registra avisos de OpenJPEG,
  JBIG2 e qcms e de suas integrações PDF.js. Não foi atestada uma cadeia completa de
  versões/fontes/licenças de cada transitivo, inclusive QuickJS, nesta correção.
- **Uso e isolamento:** a extração usa módulos locais com `wasmUrl: './wasm/'`,
  `isEvalSupported: false`, sem viewer nem execução de scripts do documento;
  `extract.html` e a allowlist nativa restringem os recursos. A presença de um wasm
  no APK não comprova que foi carregado/exercitado pelo corpus nem que um advisory
  de um parser é inalcançável. O runtime WebView/Android do aparelho não foi
  inspecionado nesta sessão.
- **Cobertura e pendência:** a consulta `npm/pdfjs-dist@6.4.299` está incluída nos
  167 resultados históricos desta execução. Não houve consulta individual atestada
  de OpenJPEG, JBIG2, qcms ou QuickJS por versão/commit. O critério de auditoria tem
  cobertura documentada, mas a verificação desses transitivos permanece **parcial**:
  mapear versões/fontes do bundle e revisar advisories aplicáveis antes de distribuir,
  sem declarar os componentes livres de vulnerabilidades com base no resultado npm.

## Regressão da correção do Code Review

- **Red reproduzido:** o teste anterior havia deixado `app-release.apk` descartável
  no caminho canônico. Essa presença foi confirmada antes de alterar o script.
- **Build real repetido:** `test-release-signing.ps1 -Sdk C:\Android\Sdk -BuildApks`
  passou com os dois APKs e todas as verificações de assinatura/versão. Após o retorno,
  confirmou-se que `app/build/outputs/apk/release/` não existia mais.
- **Falha parcial simulada:** uma cópia inalterada do script em pasta isolada foi
  executada com um substituto da CLI Gradle que escreve APKs no diretório principal
  e em `splits/`, mais metadata, e retorna erro no primeiro `assembleRelease`.
  O `finally` removeu todo o output e a chave temporária, restaurando ambiente e
  localização do chamador. Esse cenário valida o fluxo de limpeza com um dublê do
  processo externo; não é evidência de falha real do Gradle ou do armazenamento.
- **Escopo de exclusão:** no mesmo ensaio isolado, sem `-BuildApks`, um APK sentinela
  preexistente permaneceu intacto. A limpeza só é armada ao iniciar o build descartável;
  caminhos absolutos são conferidos e links/reparse points são rejeitados.
- Os nove hashes web/wasm da tabela foram confrontados com os assets locais sem
  divergências. A suíte Kotlin/lint descrita anteriormente não foi repetida nesta
  correção restrita a PowerShell/documentação; o teste completo de assinatura foi.

## Pendências remanescentes no S24 FE Android 16

O ensaio físico reduzido registrado abaixo não cobre os itens seguintes:

- Estabelecer/proteger a chave definitiva de distribuição e validar sua recuperação.
- Preparar dados sintéticos e inspecionar o backup protegido; a realização do
  backup preventivo foi confirmada pelo usuário, mas seu conteúdo não foi auditado.
- Comparar todas as relações, avaliações, histórico, perfil/recusas/conversas/listas,
  configurações, documentos/pontos e recursos locais após atualização e reinício.
- Ensaiar restauração, falha/interrupção e reabertura coerente em bancada isolada.
- Registrar os artefatos definitivos, concluir a auditoria do acervo e obter aceite humano.

Procedimento seguro e limites de recuperação: [../RELEASE.md](../RELEASE.md).
Não usar downgrade, desinstalação ou limpeza como correção automática. Esta evidência
não conclui os critérios físicos da #45 nem autoriza fechar a spec #24.

## Ensaio físico de atualização — 29/10/2026

- **Build:** `master` no commit `6b9df8a482e1da5ac1a296a03eaf555792b4cb75`;
  `:app:assembleRelease` com `versionCode=2` e `versionName=0.1.1` concluiu com
  sucesso usando JDK 17 e SDK 36.0.0. O APK é candidato de QA, assinado com a
  `debug.keystore` local emparelhada com a instalação existente; não é uma chave
  definitiva de distribuição.
- **APK:** `br.com.voxlibris`, `versionCode=2`, `versionName=0.1.1`, assinatura
  v2 válida, SHA-256 `C461E3F89F224A8601B28F3FFB5A0FFD577AAF4087CAE2DBC0324636E51CD0A8`.
  SHA-256 do certificado: `3922768d7a2173e9b92cfe20392fab9ef94e2c8dfe39661414a5b16c29a28518`.
- **Instalação anterior:** Galaxy S24 FE (`SM-S721B`), Android 16 / SDK 36,
  build `BP4A.251205.006.S721BXXSEDZI1`; pacote `br.com.voxlibris` versão
  `0.1.0`/`versionCode=1`, depurável. O APK instalado foi extraído para verificação;
  seu certificado tinha o mesmo SHA-256 do candidato.
- **Atualização:** `adb install -r` retornou `Success`. PackageManager reportou
  `versionCode=2`, `versionName=0.1.1`, sem flag `DEBUGGABLE` e com a assinatura
  esperada. `firstInstallTime` permaneceu `2026-10-28 18:49:52`; `lastUpdateTime`
  passou a `2026-10-29 10:48:52`. Não foi usada desinstalação ou limpeza de dados.
- **Abertura e logs:** `monkey -p br.com.voxlibris 1` abriu
  `br.com.voxlibris/.MainActivity`, confirmada como atividade em primeiro plano,
  com processo ativo. O recorte de logcat desse processo não mostrou `FATAL EXCEPTION`,
  `AndroidRuntime`, `SQLiteException` ou `ANR`.
- **Integridade dos dados:** antes da atualização, uma cópia do banco Room principal
  foi lida sem expor conteúdo: tabelas `books=0` e `readings=0` (também sem linhas
  em bibliotecas e avaliações). O PackageManager preservou a instalação durante o
  update. Como a release resultante não é depurável, `run-as` recusou acesso ao banco
  pós-atualização; portanto não há comparação direta pós-update de todas as tabelas.
  Este ensaio não demonstra preservação de registros de leitura que não existiam na
  linha de base nem substitui a checagem funcional completa após reinício.
- **Resultado:** atualização assinada aprovada pelo Android com certificado igual,
  aumento de versão e abertura normal. A chave definitiva e as validações pendentes
  acima continuam necessárias antes do aceite final da #45.
