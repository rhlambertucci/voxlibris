# Ensaio descartável de confirmação bibliográfica

Pergunta: [Validar confirmação bibliográfica automática no Android](https://github.com/rhlambertucci/voxlibris/issues/23).

Abra **review.html** por duplo clique para revisar os resultados reais capturados no S24 FE e explorar os dez percursos simulados. É um arquivo autocontido: não consulta catálogos nem exige servidor. Os botões de consulta ficam desativados fora do APK. `assets/demo.html` é a mesma bancada antes de carregar evidências. Não é uma proposta de interface de produção.

Leia [RESULTS.md](RESULTS.md) para evidências, limites e parecer pendente; [SOURCES.md](SOURCES.md) documenta fontes oficiais, condições e privacidade.

## Reproduzir a bancada Android

Pré-requisitos usados: Windows/PowerShell, JDK 17, Android SDK em `%LOCALAPPDATA%/Android/Sdk`, plataforma/build-tools 36.0.0, chave Android debug local existente. Sem biblioteca de terceiros ou instalação de dependência de produção.

```powershell
& ./prototypes/bibliographic-check/build.ps1
& "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" install prototypes/bibliographic-check/build/voxlibris-bibliography-lab.apk
& "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" shell am start -n org.voxlibris.bibliographylab/.BibliographyActivity
```

Instalar em outro dispositivo não constitui validação de suporte. No S24 FE já ensaiado, use `install -r` para preservar os registros; a bancada identifica lotes anteriores e não os repete. Os botões acionam consultas somente em uma instalação ainda sem registro. Não apague registros para forçar repetição nesta sessão. A reprodução futura faz chamadas reais e deve respeitar as condições e a autorização do leitor.

No APK, primeiro **Consultar Open Library no Android**, depois, com autorização, **Consultar Wikidata no Android**. São seis buscas por catálogo (cinco títulos e um controle inventado), mais até duas leituras agrupadas de entidades/autores no Wikidata. HTTPS direto pelo telefone, sem encaminhamento de rede pelo computador, chave, conta ou inferência. Solicitações serializadas, intervalo mínimo de 1.250 ms entre inícios, timeout, tamanho de resposta limitado e nenhuma repetição automática. Não é um coletor de catálogo.

Os arquivos públicos de evidência ficam em `/sdcard/Android/data/org.voxlibris.bibliographylab/files/`: `requests.json`, `evaluation.json`, `wikidata-requests.json` e `wikidata-evaluation.json`. Não há credenciais nesse pacote. `adb pull` copia exclusivamente esses registros. O aplicativo não lê outras bancadas nem arquivos de livros.

## Percorrer situações simuladas

Selecione uma situação e pressione **Iniciar cenário**, depois **Receber resposta simulada**. Pode trocar livremente de situação ou voltar ao resultado real. Nenhum desses percursos usa rede. Teclado: Tab para botões; setas, Home e End nas abas.

Para a captura reproduzível no Android foi usada também uma entrada de diagnóstico restrita ao número do cenário, equivalente aos dois cliques acima:

```powershell
& "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" shell am start --activity-clear-top -n org.voxlibris.bibliographylab/.BibliographyActivity --ei scenario 8
```

Aceita somente índices 0–9, sem scripts, URLs ou títulos livres. Salva `scenario-<índice>.json` com o estado simulado. `--ei scenario -1` volta à apresentação dos resultados reais sem repetir consultas. O JSON de cenário registra `networkRequests: 0` porque esse caminho não chama o transporte; não é uma medição de tráfego de todo o telefone.

## Captura e separação de responsabilidades

- `BibliographyActivity.java`: transporte nativo limitado a destinos e candidatos fixos, registro de respostas e invólucro WebView.
- `assets/demo.html`: módulo puro de correspondência e interface descartável, compartilhados entre APK e revisão offline.
- `requests.json` / `wikidata-requests.json`: respostas HTTP originais, com URLs, horários e tempos, vindas do telefone.
- `evaluation.json`: decisão Open Library e resposta reutilizada do modelo.
- `wikidata-evaluation.json`: decisões e dados necessários à correspondência, compactados após a coleta, sem duplicar os corpos completos por candidato. As respostas integrais continuam no log anterior.
- `evidence/`: dez estados simulados capturados no Android e duas capturas de tela.

A versão final da bancada reduz os campos pedidos para autores Wikidata a rótulos/aliases/info e seleciona claims relevantes antes de atravessar a ponte WebView. A coleta original pediu também claims de autores; **não foi refeita**. Seus URLs exatos estão no log. Isso reduz dados e evita replicar grandes respostas por candidato. O relatório distingue coleta original e ajuste posterior de armazenamento/apresentação.

Nenhuma alteração é incorporada à produção. Branch descartável `prototype/confirmacao-bibliografica`, baseada em `e5b02a654b8f3798e4ee1902696abc2400cd1712`. Sem PR ou merge.
