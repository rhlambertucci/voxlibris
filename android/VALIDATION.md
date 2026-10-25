# Validação da issue #25

Data: 25/10/2026. Branch de entrega: `feat/25-cadastro-offline`, criada de `master` (`5e611c8`). A implementação e as correções da #25, originalmente sobre `prototype/fluxos-navegacao`, foram reaplicadas nessa branch sem incluir o protótipo. Nenhum arquivo local anterior e não versionado foi incluído.

## Base Git

Em 25/10/2026, os oito commits originais da #25 foram reaplicados, na ordem, em worktree separado. A branch `prototype/fluxos-navegacao` (`d3869e3` mais os commits originais) e o checkout principal permaneceram intactos. `git diff --name-only master..HEAD` contém apenas `.gitignore` e `android/`; nenhum arquivo de `prototypes/` ou `GLOSSARY.md` foi incluído. Os commits reaplicados nesta branch são `0a4d664`, `df0b3da`, `bb87420`, `1834f18`, `034a41e`, `7ee1f9e`, `6f5db29` e `3b08f2c`. O patch de `.gitignore` + `android/`, excluindo este arquivo de validação, é idêntico ao diff original revisado (`174a8d194b17b90cc46f6c7c080e3aa94f4a7dbc`); antes desta atualização documental, o conteúdo revisado correspondia à árvore `android/` `d368212f24e2ae80d355a68e13a450a3793c9a46`. Após a transferência, unidade **7/7**, compilação dos testes instrumentados, lint com **0 erros** e `assembleDebug` foram aprovados.

## Evidências automáticas

- Build Kotlin e APKs de aplicativo/instrumentação aprovados com JDK 17, SDK 36, AGP 9.0.1 e Gradle 9.1.0.
- Suíte unitária completa: **7 testes, nenhuma falha**. Casos de uso públicos de acervo com armazenamento substituído, sem testar estrutura interna ou árvore Compose. O sétimo teste cobre a persistência do tema pela fronteira do acervo.
- Suíte Android completa final no emulador isolado API 36: **5 testes, nenhuma falha**, com Wi-Fi/dados móveis desligados e fonte 130%. Inclui Room em disco, rollback após escrita SQL, reabertura, interface cadastro/edição/temas e recuperação de erro ao navegar.
- S24 FE reconhecido como SM-S721B / Android 16: **5 testes instrumentados da versão final passaram**, incluindo percurso Compose, regressão de recuperação e Room real. A suíte passou também em modo avião, Wi-Fi desligado e fonte 130%, com ausência de rede ativa confirmada antes e depois dos testes. Rede e fonte foram restauradas aos valores anteriores ao ensaio. O script adicional de gravação/consulta entre processos também passou no aparelho. O APK corrigido foi instalado com `install -r`, preservando o banco.
- Reinício entre processos: `verify-process-persistence.ps1` executa uma instrumentação que grava, encerra o processo e executa outra que consulta a mesma base QA. Ambas as fases passaram no S24 FE; o banco QA é separado e removido após a verificação.
- Lint: **0 erros**. Avisos remanescentes informam novas versões de ferramentas, dependências e alvo Android; a combinação fixada e o alvo 36 são intencionais nesta fatia.
- Arquivos textuais próprios relidos como UTF-8 estrito, sem sinais de corrupção; `git diff --check` aprovado. Sem chamadas de logs de dados pessoais ou segredos em fontes de produção.
- OSV: nenhuma vulnerabilidade conhecida retornada para as 105 coordenadas Maven únicas identificadas na árvore runtime. Licenças/versões e limites dessa consulta documentados no README.

O teste de regressão de recuperação injeta ausência da tabela de livros somente num banco descartável. Fechar um Room e consultar a mesma instância fechada não produziu a falha determinística esperada; essa estratégia foi substituída. Isso não simula reparo de corrupção nem autoriza alteração destrutiva de bancos de produção.

## Standards

Revisão independente do diff desde a base: nenhuma violação demonstrada de padrão documentado nem smell que justificasse refatoração nesta fatia. O revisor também identificou o defeito funcional listado no eixo Spec. UTF-8 e diff conferidos pelo revisor; revisão estática, sem reexecução de testes.

## Spec

Um achado Recomendado, identificado pelos dois revisores: trocar de aba após falha inicial de leitura eliminava a mensagem/recuperação e apresentava falso acervo vazio. Corrigido em `7afebdc`: erro de carregamento separado de mensagens transitórias, recuperação persistente e bloqueio do cadastro enquanto falha a consulta do acervo. Ambos os revisores deram sign-off por inspeção do diff; a regressão Android passou posteriormente no emulador.

Nenhum outro desvio fundamentado ou extra relevante encontrado na fatia #25. Cadastro sem arquivo, autor desconhecido, opcionais, decisão sobre duplicata, identidade da obra, atomicidade e quatro destinos/temas presentes. Isso não equivale ao aceite da spec completa #24.

Totais da revisão anterior (em `7afebdc`): Standards, nenhuma violação pendente; Spec, um achado corrigido, nenhum bloqueante identificado. Essa conclusão foi superada pela revisão final abaixo.

## Revisão independente final

Nova revisão em dois eixos, realizada antes da transferência sobre o conteúdo equivalente ao diff `d3869e3...7eef80a`, encontrou um desvio de fronteira e dois defeitos menores:

- **Standards:** o `CatalogViewModel` lia e gravava o tema diretamente pelo DAO, contornando as fronteiras públicas `Catalog`/`BookStore` documentadas no README. Corrigido: o tema passou a integrar `BookStore`/`Catalog`, com teste de caso de uso; o ViewModel usa somente a fronteira pública, e o teste de persistência também semeia e verifica o tema por essa fronteira.
- **Spec:** a mesma mensagem de erro era exibida no topo da tela e novamente no formulário, com anúncio duplicado para leitor de tela. A repetição no formulário foi removida.
- **Spec:** o teste Compose passou a exercitar foco e erro do formulário também no tema Noturno, ampliando a evidência de rótulos e controles nos dois temas.

Permanecem como limitações registradas: o tema Noturno é aplicado pelo Compose depois da leitura do Room, então a janela nativa pode aparecer clara por um instante no início a frio; a seleção manual de capa não teve ensaio físico específico; e a validação com TalkBack foi adiada para a #47, sem ser requisito da #25.

Após as correções: unidade **7/7**, compilação dos testes instrumentados e lint com **0 erros**. O teste instrumentado novo não foi reexecutado nesta etapa por ausência de aparelho conectado; a execução anterior de cinco testes no S24 FE continua sendo a evidência física.

Confirmação final sobre `6f5db29` (equivalente a `aa0e37a`): **Standards, passa** — a fronteira foi corrigida e não há violação documentada remanescente; **Spec, passa** — o erro duplicado foi removido, o teste de Noturno é coerente e não há bloqueante. Permanecem apenas as limitações e evidências pendentes acima, além da execução física do teste instrumentado novo.

## Reemissão da revisão na branch de entrega

A revisão final foi reemitida contra o HEAD de `feat/25-cadastro-offline`. Como o patch de `.gitignore` + `android/`, excluindo este arquivo de validação, é idêntico ao do conteúdo revisado (`174a8d194b17b90cc46f6c7c080e3aa94f4a7dbc`), e as únicas diferenças são a documentação da transferência e a ausência intencional do protótipo, os achados, as correções e o sign-off permanecem válidos. Resultado reemitido: **Standards, passa**; **Spec, passa**, sem novo achado. A execução física do teste instrumentado novo e o ensaio manual do seletor de capa seguem pendentes por ausência de aparelho.

## Validação no S24 FE após a transferência

Em 25/10/2026, a reexecução do teste instrumentado do tema Noturno e o ensaio manual do seletor de capa não foram executados porque não havia aparelho disponível: `adb devices` retornou vazio e o acesso a dispositivos estava desligado. Nenhuma instalação, desinstalação, limpeza de dados ou alteração foi feita no S24 FE. A pendência não bloqueia a correção da branch e deve ser resolvida antes da integração.

## Interface e limites de aceite

Capturas reais abertas e inspecionadas em `.impeccable/review/qa/`: detalhe Papel, Perfil Noturno e detalhe Noturno, em telefone 1080×2400/densidade 420, fonte 130%. Textos, rótulos e controles visíveis sem recorte nessas capturas. O teste de formulário também verificou retorno de foco ao título inválido. Não foi executado detector HTML/CSS em código nativo.

Revisão visual independente: um achado de continuidade cromática, por papéis Material 3 ainda nos padrões violetas. Os papéis de navegação, superfícies, contornos e divisórias foram completados com a paleta quente. Após recaptura das mesmas três telas, o revisor marcou o achado como **resolvido**, disposição **ship**, restrita à correção e às capturas avaliadas. A suíte de cinco testes Android passou novamente após o ajuste. Não houve uma nova concepção de identidade visual; a autoridade continua sendo o protótipo e as decisões da spec.

A repetição final de UI no S24 FE ficou inicialmente impedida pela tela de bloqueio segura. Após o leitor desbloquear o aparelho e autorizar a continuação, a suíte final de cinco testes passou, inclusive offline e com fonte 130%. Capturas físicas em `.impeccable/review/s24/qa/` foram abertas e inspecionadas: detalhe Papel, Perfil Noturno e detalhe Noturno, sem sobreposição ou recorte indevido do conteúdo visível. A sinopse e os demais metadados continuam acessíveis por rolagem.

Em retorno posterior, o leitor declarou realizado o aceite humano da interface da #25 no Galaxy S24 FE e aprovou apresentação visual, navegação e atalhos, sem solicitar alterações nesses aspectos. Em nova decisão, adiou a validação com TalkBack para uma versão futura, por não ser requisito obrigatório da #25. A pendência foi registrada na #47, e o critério de leitor de tela real da #46 permanece em aberto para o aceite integrado. A #25 continua exigindo foco, rótulos e controles nos dois temas, cobertos pelos testes e pela inspeção visual; este aceite não é apresentado como comprovação de TalkBack nem de seleção manual de capa. A assinatura definitiva do APK foi adiada para a etapa final do projeto; a identidade estável `br.com.voxlibris` e a estratégia de atualização com a mesma assinatura permanecem definidas, e a #45 segue responsável pela chave protegida, pelo ensaio de atualização e pela preservação dos dados.

A preferência informada para sugestões durante a digitação e obtenção de capa bibliográfica online pertence à #29. A issue já prevê busca/seleção/revisão e preservação do cadastro offline, mas esses dois detalhes de interação ainda não estão explícitos nos critérios. Foi publicado um comentário com complementos propostos, sem modificar o corpo da #29 ou acrescentar requisitos à #25.

A avaliação dos critérios restantes da #25 não encontrou impedimento para o encaminhamento ao Code Review independente. A seleção manual de capa está implementada e sua persistência é verificada com Room, mas o leitor não relatou um ensaio específico do seletor de imagens; essa evidência permanece pendente para o aceite final, junto da #47, sem bloquear a revisão. Os demais critérios — instalação e identidade estável, persistência após reinício, cadastro/edição, autor desconhecido, metadados opcionais, duplicata sem fusão, navegação/temas, atomicidade, testes públicos, dependências e ausência de segredos em logs — têm evidência registrada acima.

APK instalado é de desenvolvimento, assinado com a chave local do Android. A assinatura definitiva foi adiada para a etapa final, conforme decisão do leitor; a chave local e a identidade estável permanecem válidas para os ensaios desta fatia. Distribuição final, ensaio protegido de atualização/recuperação e preservação de dados continuam sujeitos ao fluxo da spec. Nenhuma release, push, merge ou fechamento de issue foi executado.
