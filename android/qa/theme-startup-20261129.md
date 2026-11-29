# #48 — validação de cold start nos temas Noturno e Papel no S24 FE, 29/11/2026

## Linha de base

- Branch: `fix/48-tema-noturno-splash`, commit de código `2a301c65c81db0128d3217cacad32626956b2906` (sobre `ca6ef4a` e `master` `8e4385b`).
- Aparelho: Samsung Galaxy S24 FE (`SM-S721B`, `RQCY4048S2F`), Android 16 / API 36.
- Instalação isolada para o ensaio: `br.com.voxlibris.qa48` + `br.com.voxlibris.qa48.test` (mantendo o aplicativo pessoal `br.com.voxlibris` `0.1.3` / `4` intacto).

## Teste instrumentado no aparelho

- `am instrument -w -e class br.com.voxlibris.StartupThemePersistenceTest br.com.voxlibris.qa48.test/androidx.test.runner.AndroidJUnitRunner`:
  - `StartupThemePersistenceTest.synchronousThemeReadMatchesPersistedRoomSettingAcrossPaperAndNight`: **`OK (1 test)`** em `0,119 s` (incluindo leitura síncrona com o banco Room ainda aberto / WAL ativo antes de `close()` e após reabertura).

## Validação física de cold start e reabertura

1. **Noturno persistido (`am force-stop br.com.voxlibris.qa48` + `am start -W`):**
   - `LaunchState: COLD`, `TotalTime: 601 ms`.
   - `MainActivity` (`qa48-night-main.png`) e `ReaderActivity` (`qa48-night-reader.png`, livro `TemaQA48`) abriram diretamente em fundo `#12100D` com ícones claros nas barras de status e navegação, sem superfície clara perceptível antes do conteúdo (`qa48-cold-night.mp4`).
2. **Papel persistido (após alternar Noturno → Papel e `am force-stop br.com.voxlibris.qa48`):**
   - `LaunchState: COLD`, `TotalTime: 609 ms`.
   - `MainActivity` (`qa48-paper-main.png`) e `ReaderActivity` (`qa48-paper-reader.png`) abriram em fundo `#F6F1E5` com ícones escuros nas barras de status e navegação, sem regressão visual (`qa48-cold-paper.mp4`).
3. **Confirmação visual humana no aparelho:** o responsável testou a abertura direta no S24 FE e confirmou **"Está correto."**.

## Evidências locais

- Em `C:/Android/issue48-qa`: `qa48-cold-night.mp4`, `qa48-night-main.png`, `qa48-night-reader.png`, `qa48-cold-paper.mp4`, `qa48-paper-main.png`, `qa48-paper-reader.png`.
