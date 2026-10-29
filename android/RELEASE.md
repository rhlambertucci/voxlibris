# APK assinado, atualização e recuperação — #45

Este procedimento não publica release/tag, não faz merge e não fecha a spec #24.
O aceite exige ensaio real no Galaxy S24 FE Android 16; build, testes com dublês,
Room em ambiente de teste e revisão estática são evidências distintas.

Estado desta implementação e evidências de 29/10/2026:
[qa/signed-update-20261029.md](qa/signed-update-20261029.md). O ensaio físico e a
identidade definitiva de distribuição estão pendentes; este roteiro não os comprova.

## Identidade e chave

- `applicationId` e namespace: `br.com.voxlibris`, sem sufixo na distribuição.
- `versionCode`: inteiro explícito de 1 a 2100000000, estritamente maior a cada atualização.
  `versionName`: versão explícita `MAJOR.MINOR.PATCH`, com sufixo opcional, como `0.1.0-qa`.
- Esquema Room atual: 13. A #45 não altera o esquema. Preservar os esquemas exportados
  e a cadeia de auto-migrações 1→13; não adicionar fallback destrutivo. Mudança futura
  deve testar dados históricos e reabertura antes de integrar a release.
- A chave de debug **não é** a identidade de distribuição. Não tente substituir uma
  instalação de debug por release com outra chave: Android rejeita a atualização.
  Não desinstale nem limpe dados para contornar a rejeição.

Antes da primeira instalação definitiva, o responsável deve escolher/preservar uma
chave de distribuição. Se já houver uma, use-a: não gere outra a cada versão.
Para uma identidade nova, execute interativamente, em máquina confiável, fora do
checkout e de qualquer pasta do leitor, backup ou sincronização pública:

```powershell
keytool -genkeypair -keystore C:\ChavesPrivadas\voxlibris.jks -storetype JKS -alias voxlibris -keyalg RSA -keysize 4096 -validity 10000
```

O `keytool` solicita as senhas sem incluí-las na linha de comando. Proteja o diretório
por permissões do sistema e disco criptografado. Mantenha cópia offline criptografada
da chave e recuperação das senhas separada do backup do leitor; ensaie sua abertura.
Perder a chave pode impedir atualizar a instalação. Não prometa rotação automática.
Nunca envie chave, senhas, tokens ou backup pessoal ao Git, chat ou logs.
As extensões de keystore são ignoradas pelo Git como defesa adicional, não como cofre.

Exporte apenas o certificado público (`keytool -exportcert`, sem `-rfc`) e registre
seu SHA-256, por exemplo com `Get-FileHash -Algorithm SHA256`. Guarde esse fingerprint
em registro confiável externo ao APK candidato. Ele é público, mas deve ser confiável:
copiar o fingerprint do próprio candidato não comprova continuidade de identidade.

## Build de distribuição

JDK 17, SDK plataforma 36 e build-tools 36.0.0. A partir de `android/`, configure
**no processo atual** as variáveis abaixo, carregando senhas de um gerenciador de
segredos ou entrada mascarada, nunca de argumentos `-P`, arquivo versionado ou literal
no histórico do terminal:

| Variável | Conteúdo |
| --- | --- |
| `VOXLIBRIS_KEYSTORE` | Caminho absoluto de arquivo existente fora do repositório |
| `VOXLIBRIS_STORE_PASSWORD` | Senha do keystore |
| `VOXLIBRIS_KEY_ALIAS` | Alias da chave privada preservada |
| `VOXLIBRIS_KEY_PASSWORD` | Senha da chave privada |
| `VOXLIBRIS_CERT_SHA256` | Fingerprint SHA-256 público previamente registrado |

Não há valor secreto padrão nem fallback para chave de debug/artefato sem assinatura.
A configuração é validada em `preReleaseBuild`: credenciais completas, versão,
localização da chave, acesso à chave privada e certificado confiável. A verificação
entre APKs abaixo continua obrigatória: o build isolado não conhece versões já instaladas.
Não use `--info`, `--debug`, build scans, captura de ambiente ou cache de configuração
com credenciais. O build rejeita cache de configuração quando elas estão presentes.
Use processo descartável do Gradle e remova as variáveis ao terminar:

```powershell
try {
    .\gradlew.bat :app:assembleRelease '-PvoxVersionCode=1' '-PvoxVersionName=0.1.0' --no-daemon --no-configuration-cache --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build de distribuição falhou.' }
} finally {
    'VOXLIBRIS_KEYSTORE','VOXLIBRIS_STORE_PASSWORD','VOXLIBRIS_KEY_ALIAS','VOXLIBRIS_KEY_PASSWORD','VOXLIBRIS_CERT_SHA256' |
        ForEach-Object { [Environment]::SetEnvironmentVariable($_, $null, 'Process') }
}
```

O exemplo pressupõe variáveis carregadas antes do `try`. Use o próximo versionCode
do registro de distribuição, não reutilize `1`. Arquivo: `app/build/outputs/apk/release/app-release.apk`.
Copie cada APK validado para arquivo de versões, sem incluir chave ou senhas.
O APK é público; os dados do leitor não são insumos do build.

Antes de instalar, confira assinatura criptográfica válida, exatamente um assinante
confiável, identidade, ausência de debug e progressão de versão:

```powershell
.\verify-release-apk.ps1 -Apk C:\APKs\voxlibris-2.apk -PreviousApk C:\APKs\voxlibris-1.apk -CertificateSha256 <fingerprint-confiavel> -Sdk C:\Android\Sdk
```

Na primeira instalação omita `-PreviousApk`. O script usa `apksigner verify` e
`aapt2 dump badging` do SDK e retorna somente identidade, versões e hashes públicos.
Ele não instala, não acessa dados, não decide a recuperação nem comprova migração.

Regressão local da assinatura, sem dispositivo nem chave definitiva:

```powershell
.\test-release-signing.ps1 -Sdk C:\Android\Sdk -BuildApks
```

O teste gera chave descartável fora do repositório, verifica falhas de configuração,
builda dois APKs de release, confere identidade/versões e rejeita fingerprint errado e
downgrade. Depois de iniciar o primeiro build descartável, o bloco `finally` remove
todo o diretório gerado `app/build/outputs/apk/release/`, inclusive se um build ou
verificação falhar; também remove a chave e os APKs temporários. Sem `-BuildApks`,
os outputs de release não são tocados. Arquive qualquer APK definitivo fora desse
diretório antes do ensaio: o Gradle reutiliza os mesmos nomes. **Os APKs descartáveis
não são artefatos de distribuição e não devem ser instalados sobre dados reais.**

## Ensaio no S24 FE Android 16

Só comece com acesso autorizado ao aparelho, bateria/espaço suficientes, chave
definitiva recuperável e backup protegido exportado e validado. Se já há dados,
documente identidade/certificado/versionCode da instalação antes de qualquer mudança.
Não use `adb uninstall`, `pm clear`, instalação forçada com downgrade ou harness que
reinstala/limpa o aplicativo. Testes instrumentados usam dados isolados, mas o Gradle
pode reinstalar APKs: não execute `connectedDebugAndroidTest` sobre o acervo pessoal.

1. Registre modelo, Android/build do sistema, data, commit inicial/candidato,
   versionCode/versionName, hashes dos APKs, fingerprint confiável e espaço livre.
   Não registre serial pessoal, títulos privados, conversas, senhas ou tokens.
2. Em aparelho sem instalação conflitante, instale o APK inicial assinado pelo
   instalador Android. Também é possível `adb -s <serial> install -r <apk-inicial>`
   em bancada autorizada. Confirme a versão no Android.
3. Pela interface pública do app, crie dados **sintéticos**: dois livros (um sem
   documento), duas bibliotecas e relações; metadados/capa; avaliação parcial e
   comentário; histórico com datas ausentes e releitura; perfil declarado/recusas,
   contexto, conversa e lista; tema/aparência/velocidade/voz; EPUB/PDF e pontos.
   Prepare áudio e anote recursos locais disponíveis/ausentes. Recursos que dependem
   de autenticação devem ser exercitados pelo responsável sem registrar credenciais.
4. Exporte backup com senha, incluindo documentos, por **Backup com senha**. Guarde
   cópia fora do aparelho. Inspecione por **Restaurar backup → Inspecionar backup sem
   substituir**; confirme inventário e cancele para preservar o estado atual. Registre
   apenas contagens e resultado. Um backup sem documentos exige reimportação segura.
5. Encerre o app. Verifique os dois APKs com o script e instale o candidato sobre o
   inicial, mesma identidade/assinatura, versionCode maior. Não desinstale.
   Se Android recusar assinatura/versão/espaço, pare e preserve a instalação.
6. Abra, compare todos os conjuntos do passo 3, force apenas encerramento normal do
   processo e reabra; repita após reinício do aparelho. Confira ponto compartilhado,
   leitura silenciosa, áudio e recursos locais. Não basta contar livros.
7. Exporte também backup pós-atualização. Modifique dados sintéticos e restaure a
   cópia anterior mediante prévia/confirmação explícita. Confira substituição sem
   fusão e cópia preventiva; no mesmo aparelho, credenciais/vozes/arquivos alheios
   permanecem. Áudio preparado não integra o backup: reconferir/repreparar, não
   confundir essa regra com perda durante uma atualização normal.
8. Na bancada sintética, ensaie interrupção antes da confirmação e encerramento do
   processo durante restauração, sem cortar energia nem corromper arquivos à mão.
   Reabra e confira coerência do estado e voz. Não há garantia de atingir uma fase
   específica pelo timing manual: os testes `RestorePersistenceTest` exercitam
   separadamente falhas após publicação de voz e commit, com Room/arquivos reais.
   Registre o que foi de fato atingido, sem chamar simulação de teste físico.
9. Registre evidências sanitizadas e resultado por conjunto em `qa/`. Qualquer falha
   bloqueia a distribuição. O aceite humano e o ensaio físico não estão implícitos
   em um build/teste automatizado aprovado.

## Recuperação e limites

- Falha na instalação: preserve o app e os backups; corrija causa externa e repita
  a atualização válida. Não apague os dados como tentativa de correção.
- Falha na abertura/migração: não limpar dados. Preserve backups e APKs assinados.
  Prepare correção **com versionCode maior**, mesma chave e migração não destrutiva;
  repita o ensaio antes de instalar. A última cópia exportada é a referência de
  recuperação disponível ao leitor, não os arquivos privados inacessíveis via `run-as`
  de um release não depurável.
- Restauração falha/interrompida: reabra primeiro. A implementação usa transação Room,
  cópia preventiva e journal de publicação da voz. Se abrir, confira os dados e use
  inspeção/confirmação para uma cópia válida. Se não abrir, requer APK corretivo;
  não prometa botão de recuperação inacessível nem extração universal pelo Android.
- Um APK anterior pode ter versionCode menor e esquema incompatível. Android pode
  proibir downgrade; `adb install -d` não é plano de recuperação. Reinstalar após
  desinstalação apaga dados e credenciais, e fica fora deste procedimento seguro.
- Backup não contém credenciais, modelos/vozes nem áudio preparado. Em aparelho novo
  é preciso autenticar, instalar recursos e, se necessário, reimportar os mesmos
  documentos. Não prometa restaurar backup novo em app antigo.

## Segurança antes da distribuição

Use `:app:writeReleaseDependencyInventory` para gerar
`app/build/reports/release/runtime-dependencies.json` com as coordenadas Maven
**resolvidas** de `releaseRuntimeClasspath`. Consulte essas coordenadas no OSV
(`/v1/querybatch`) e leia os advisories retornados, registrando data e limitações.
Consulte também `npm/pdfjs-dist` na versão de `assets/pdfjs/pdf.mjs`.
O inventário não cobre sozinho dependências nativas embarcadas, modelos ou a cadeia
de build. O SHA-256 fixado de Sherpa verifica procedência, não ausência de falhas.
Revise advisories upstream de componentes nativos e ferramentas quando distribuí-los.
Varra os arquivos versionados por chaves privadas, keystores, senhas/tokens literais,
URLs autenticadas e dados pessoais; registre somente caminhos/contagens, nunca valores.
Corrija achados relevantes antes de distribuir. Ausência de resultado em um catálogo
não é garantia de segurança.

Referências oficiais: Android Developers, *Sign your app*, *Version your app*,
*apksigner* e Room *Migrate your Room database*; OSV, API *querybatch*. Não usar uma
consulta histórica de segurança como comprovação da próxima distribuição.
