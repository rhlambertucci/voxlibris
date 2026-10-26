# VoxLibris — instruções para agentes

## Coordenação técnica — CORTEX

A Thread 00 atua como coordenadora técnica do projeto e segue as instruções de `CORTEX_v4.9.md`.

> **Documento local, não versionado.** `CORTEX_v4.9.md` e `MODELOS.md` ficam fora do repositório e não acompanham um clone ou um worktree novo. A ausência deles é esperada. Sem acesso ao documento, solicite o contexto pertinente à Thread 00; não presuma o conteúdo.

Antes de orientar decisões de arquitetura, distribuição de tickets, implementação paralela, Code Review ou integração, consulte a versão vigente desse documento.

Os agentes executores devem seguir também as instruções locais aplicáveis ao projeto e às respectivas skills.

O CORTEX não substitui as instruções específicas dos agentes nem executa diretamente código de produção na Thread 00.

Na ausência de acesso ao documento ou às informações necessárias sobre o ambiente, solicite o contexto pertinente, sem presumir que ele foi consultado.

## Agent skills

### Issue tracker

Issues deste projeto são acompanhados no GitHub Issues. Consulte `docs/agents/issue-tracker.md`.

### Triage labels

Use os cinco rótulos padrão de triagem: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human` e `wontfix`. Consulte `docs/agents/triage-labels.md`.

### Domain docs

Este projeto usa documentação de domínio single-context. Consulte `docs/agents/domain.md`.

Hoje **não existem** `GLOSSARY.md` nem `docs/adr/`. Quando forem criados, passam a ser a fonte de vocabulário e de decisões; não os prometa nem os crie sem demanda real.

## Verificação antes de abrir ou atualizar um PR

O CI (`.github/workflows/android.yml`) roda exatamente este comando, a partir de `android/`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --console=plain
```

Equivalente POSIX (é o que o CI executa): `sh gradlew :app:testDebugUnitTest :app:lintDebug --console=plain`.

- Teste unitário quebrado ou erro de lint reprovam o check; avisos de lint não reprovam.
- O workflow instala JDK 17, plataforma 36 e build-tools 36.0.0, usa cache do Gradle e conclui em até 15 minutos.
- Testes instrumentados (`connectedDebugAndroidTest`) não rodam no CI e não exigem aparelho. O aceite físico continua manual.
- Comandos locais, dependências e escopo dos testes estão em `android/README.md`.

## Destino e escopo de PR

Todo `pull_request` executa o check **Destination and scope** (`.github/workflows/pr-scope.yml`, regra em `.github/scripts/pr-scope.sh`):

- **Destino:** base diferente de `master` gera aviso (`::warning`), não reprovação. Fluxos de release e hotfix continuam possíveis.
- **Escopo:** o diff não pode tocar `prototypes/**` nem `GLOSSARY.md`.
- **Exceção:** o rótulo `scope:proto` ou uma linha `Scope-Override: <motivo>` no corpo do PR libera a mudança e registra o motivo no log do check.
- O check inspeciona apenas caminhos, nunca conteúdo, e não exige aprovação humana, segredo ou permissão de escrita. Arquivos gerados (`build/`, `.gradle/`, `local.properties`) são ignorados.

A regra e a exceção estão detalhadas em `docs/agents/issue-tracker.md`.

## Convenções Windows/PowerShell

O projeto é desenvolvido em Windows com PowerShell. Siga `docs/agents/windows-powershell.md` para ler JSON do `gh`, escrever corpos multilinha, garantir UTF-8, transferir binários via `adb` e remover caminhos longos.

## Arquivos locais

Estes caminhos são locais e não estão versionados:

- `CORTEX_v4.9.md` e `MODELOS.md`: documentos de coordenação e de modelos.
- `Livros/`: material de leitura usado como referência, não é insumo de build.
- `prototypes/`: protótipos exploratórios; o aplicativo não depende deles e o check de escopo os protege.

## Proteção da branch principal — obrigatória para agentes executores

Antes de editar código, executar migrações ou fazer commits, confira a raiz do repositório, o worktree atual, a branch ativa e a existência de alterações pendentes (`git status`). Uma tarefa de implementação com Issue deve usar uma branch própria, correspondente ao ticket, criada a partir da base aprovada. A branch `master` é protegida para fins do fluxo de desenvolvimento: **não altere código nem registre commits diretamente nela**, salvo autorização excepcional e explícita do usuário para a tarefa específica.

Se o ambiente estiver em `master`, em branch de outro ticket ou em worktree inesperado, **não comece a implementação**. Preserve o estado existente e solicite a correção da configuração ou orientação antes de prosseguir; não troque de branch em árvore com alterações alheias. Não use `reset --hard`, `git clean`, exclusão de worktrees, force-push ou descarte de trabalho como correção automática.

Esta checagem ocorre no início de cada ticket e quando o worktree for trocado; não precisa ser repetida a cada ferramenta. Mantenha as orientações de modelo, thread e coordenação fora dos prompts operacionais.
