# Validação da issue #25

Data: 25/10/2026. Base anterior ao trabalho: `d3869e30e7c0b48888b9a42df84605e930bcf204`. Implementação `1c07020`; correção da revisão `7afebdc`. Branch mantida conforme a skill implement: `prototype/fluxos-navegacao`. Nenhum arquivo local anterior e não versionado foi incluído.

## Evidências automáticas

- Build Kotlin e APKs de aplicativo/instrumentação aprovados com JDK 17, SDK 36, AGP 9.0.1 e Gradle 9.1.0.
- Suíte unitária completa: **6 testes, nenhuma falha**. Casos de uso públicos de acervo com armazenamento substituído, sem testar estrutura interna ou árvore Compose.
- Suíte Android completa final no emulador isolado API 36: **5 testes, nenhuma falha**, com Wi-Fi/dados móveis desligados e fonte 130%. Inclui Room em disco, rollback após escrita SQL, reabertura, interface cadastro/edição/temas e recuperação de erro ao navegar.
- S24 FE reconhecido como SM-S721B / Android 16: **3 testes instrumentados da versão inicial passaram** pelo Gradle, incluindo percurso Compose e Room real. O script adicional de gravação/consulta entre processos também passou no aparelho. O APK corrigido foi instalado depois com `install -r`, preservando o banco.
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

Totais finais da revisão estática: Standards, nenhuma violação pendente; Spec, um achado corrigido, nenhum bloqueante identificado.

## Interface e limites de aceite

Capturas reais abertas e inspecionadas em `.impeccable/review/qa/`: detalhe Papel, Perfil Noturno e detalhe Noturno, em telefone 1080×2400/densidade 420, fonte 130%. Textos, rótulos e controles visíveis sem recorte nessas capturas. O teste de formulário também verificou retorno de foco ao título inválido. Não foi executado detector HTML/CSS em código nativo.

Revisão visual independente: um achado de continuidade cromática, por papéis Material 3 ainda nos padrões violetas. Os papéis de navegação, superfícies, contornos e divisórias foram completados com a paleta quente. Após recaptura das mesmas três telas, o revisor marcou o achado como **resolvido**, disposição **ship**, restrita à correção e às capturas avaliadas. A suíte de cinco testes Android passou novamente após o ajuste. Não houve uma nova concepção de identidade visual; a autoridade continua sendo o protótipo e as decisões da spec.

A repetição final de UI no S24 FE ficou impedida pela tela de bloqueio segura. Não foi tentado contornar esse bloqueio. O aparelho mantém o APK atualizado para o leitor validar. Ficam pendentes o aceite humano offline (inclusive escolha de capa), percurso com TalkBack/ordem de foco e controles em ambos os temas no aparelho. As capturas do emulador e os testes não comprovam esses pontos humanos.

APK instalado é de desenvolvimento, assinado com a chave local do Android. Assinatura definitiva protegida, ensaio de atualização/recuperação e distribuição final continuam sujeitos ao fluxo da spec. Nenhuma release, push, merge ou fechamento de issue foi executado.
