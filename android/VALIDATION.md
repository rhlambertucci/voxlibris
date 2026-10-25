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

Permanecem como limitações registradas: o tema Noturno é aplicado pelo Compose depois da leitura do Room, então a janela nativa pode aparecer clara por um instante no início a frio; e a validação com TalkBack foi adiada para a #47, sem ser requisito da #25. A seleção manual de capa, antes sem ensaio físico específico, foi exercitada no S24 FE após a transferência.

Após as correções: unidade **7/7**, compilação dos testes instrumentados e lint com **0 erros**. O teste instrumentado novo foi executado no S24 FE em 25/10/2026 e passou (**1 teste, 8,026 s**), conforme a seção de validação física abaixo.

Confirmação final sobre `6f5db29` (equivalente a `aa0e37a`): **Standards, passa** — a fronteira foi corrigida e não há violação documentada remanescente; **Spec, passa** — o erro duplicado foi removido, o teste de Noturno é coerente e não há bloqueante. Permanecem apenas as limitações acima. O teste instrumentado novo e o ensaio manual de capa foram executados no S24 FE e estão registrados abaixo.

## Reemissão da revisão na branch de entrega

A revisão final foi reemitida contra o HEAD de `feat/25-cadastro-offline`. Como o patch de `.gitignore` + `android/`, excluindo este arquivo de validação, é idêntico ao do conteúdo revisado (`174a8d194b17b90cc46f6c7c080e3aa94f4a7dbc`), e as únicas diferenças são a documentação da transferência e a ausência intencional do protótipo, os achados, as correções e o sign-off permanecem válidos. Resultado reemitido: **Standards, passa**; **Spec, passa**, sem novo achado. O teste instrumentado novo e o ensaio manual do seletor de capa foram executados no S24 FE e estão registrados na seção seguinte.

## Validação no S24 FE após a transferência

Em 25/10/2026, com o Galaxy S24 FE (SM-S721B, Android 16) conectado por USB e desbloqueado, o APK de `feat/25-cadastro-offline` foi instalado com `adb install -r`, preservando o banco e a identidade `br.com.voxlibris` (versão 0.1.0, código 1). Nenhuma desinstalação, limpeza de dados ou restauração de fábrica foi executada.

- Teste instrumentado do tema Noturno: `adb shell am instrument -w -e class br.com.voxlibris.CatalogUiTest#navigateRegisterCorrectAndSwitchThemes br.com.voxlibris.test/androidx.test.runner.AndroidJUnitRunner` → **OK (1 teste, 8,026 s)**. O caso percorreu cadastro, validação de título com foco, autor desconhecido, edição, troca para Noturno, erro de formulário no tema escuro, navegação e retorno. O teste usa banco QA isolado e descartável; o banco do leitor não foi aberto por ele.
- Capturas do teste em `.impeccable/review/s24-cover/qa/noturno-perfil.png` e `noturno-detalhe.png`, inspecionadas: tema Noturno aplicado, contraste e controles visíveis.
- Ensaio manual no acervo real, sobre a obra existente "A Metamorfose": seleção de imagem pelo seletor do sistema (imagem "CAPA 25" em `/sdcard/Download`), pré-visualização no formulário, salvamento e exibição da capa no detalhe; após `force-stop` e reabertura, a capa permaneceu visível; em seguida, "Remover capa", salvamento e nova reabertura, com retorno ao estado "Sem capa". Capturas em `.impeccable/review/s24-cover/qa/`: `qa-05-form-com-capa.png`, `qa-06-detalhe-com-capa.png`, `qa-07-reaberto-com-capa.png`, `qa-08-form-sem-capa.png`, `qa-09-detalhe-sem-capa.png` e `qa-10-reaberto-sem-capa.png`.
- Preservação de dados: antes do ensaio, o banco `voxlibris.db` (com `-wal`/`-shm`) foi copiado apenas para conferência; ao final, a comparação lógica das tabelas `books`, `settings`, `room_master_table` e `android_metadata` entre a cópia inicial e o banco final resultou **idêntica** (`equal: true`): mesma obra, mesmo `id`, mesmos metadados, capa nula e tema Papel. As cópias temporárias e a imagem de ensaio foram removidas do aparelho.
- O acervo original permaneceu com uma obra, sem capa; nenhuma obra de teste foi criada. O teste instrumentado e o ensaio de capa não alteraram o conteúdo lógico do banco do leitor.

## Interface e limites de aceite

Capturas reais abertas e inspecionadas em `.impeccable/review/qa/`: detalhe Papel, Perfil Noturno e detalhe Noturno, em telefone 1080×2400/densidade 420, fonte 130%. Textos, rótulos e controles visíveis sem recorte nessas capturas. O teste de formulário também verificou retorno de foco ao título inválido. Não foi executado detector HTML/CSS em código nativo.

Revisão visual independente: um achado de continuidade cromática, por papéis Material 3 ainda nos padrões violetas. Os papéis de navegação, superfícies, contornos e divisórias foram completados com a paleta quente. Após recaptura das mesmas três telas, o revisor marcou o achado como **resolvido**, disposição **ship**, restrita à correção e às capturas avaliadas. A suíte de cinco testes Android passou novamente após o ajuste. Não houve uma nova concepção de identidade visual; a autoridade continua sendo o protótipo e as decisões da spec.

A repetição final de UI no S24 FE ficou inicialmente impedida pela tela de bloqueio segura. Após o leitor desbloquear o aparelho e autorizar a continuação, a suíte final de cinco testes passou, inclusive offline e com fonte 130%. Capturas físicas em `.impeccable/review/s24/qa/` foram abertas e inspecionadas: detalhe Papel, Perfil Noturno e detalhe Noturno, sem sobreposição ou recorte indevido do conteúdo visível. A sinopse e os demais metadados continuam acessíveis por rolagem.

Em retorno posterior, o leitor declarou realizado o aceite humano da interface da #25 no Galaxy S24 FE e aprovou apresentação visual, navegação e atalhos, sem solicitar alterações nesses aspectos. Em nova decisão, adiou a validação com TalkBack para uma versão futura, por não ser requisito obrigatório da #25. A pendência foi registrada na #47, e o critério de leitor de tela real da #46 permanece em aberto para o aceite integrado. A #25 continua exigindo foco, rótulos e controles nos dois temas, cobertos pelos testes e pela inspeção visual; este aceite não é apresentado como comprovação de TalkBack nem de seleção manual de capa. A assinatura definitiva do APK foi adiada para a etapa final do projeto; a identidade estável `br.com.voxlibris` e a estratégia de atualização com a mesma assinatura permanecem definidas, e a #45 segue responsável pela chave protegida, pelo ensaio de atualização e pela preservação dos dados.

A preferência informada para sugestões durante a digitação e obtenção de capa bibliográfica online pertence à #29. A issue já prevê busca/seleção/revisão e preservação do cadastro offline, mas esses dois detalhes de interação ainda não estão explícitos nos critérios. Foi publicado um comentário com complementos propostos, sem modificar o corpo da #29 ou acrescentar requisitos à #25.

A avaliação dos critérios restantes da #25 não encontrou impedimento para o encaminhamento ao Code Review independente. A seleção manual de capa foi exercitada no S24 FE em 25/10/2026, com escolha de imagem, persistência após reinício e remoção persistida, sem alteração do acervo existente; a evidência está registrada na seção de validação física acima. Permanece pendente apenas a validação com TalkBack, adiada para a #47 e não exigida pela #25. Os demais critérios — instalação e identidade estável, persistência após reinício, cadastro/edição, autor desconhecido, metadados opcionais, duplicata sem fusão, navegação/temas, atomicidade, testes públicos, dependências e ausência de segredos em logs — têm evidência registrada acima.

APK instalado é de desenvolvimento, assinado com a chave local do Android. A assinatura definitiva foi adiada para a etapa final, conforme decisão do leitor; a chave local e a identidade estável permanecem válidas para os ensaios desta fatia. Distribuição final, ensaio protegido de atualização/recuperação e preservação de dados continuam sujeitos ao fluxo da spec. Nenhuma release, push, merge ou fechamento de issue foi executado.
