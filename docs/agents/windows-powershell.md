# Convenções Windows/PowerShell

O VoxLibris é desenvolvido em Windows com PowerShell. Estas convenções evitam falhas silenciosas de codificação, interpolação e caminhos longos ao operar `gh`, `git` e `adb`.

## `gh --json` com `ConvertFrom-Json`

Prefira `--json` + `ConvertFrom-Json` quando o filtro contiver `$`, aspas ou crases: no PowerShell, `$` dentro de aspas duplas é interpolado pelo shell antes de chegar ao `gh`, o que corrompe filtros e mensagens. Filtros `--jq` simples, sem `$`, continuam aceitáveis.

```powershell
# Correto: o JSON chega intacto ao PowerShell
gh issue view 50 --repo rhlambertucci/voxlibris --json number,title,body,labels |
  ConvertFrom-Json

# Evite: $ e crases competem com a interpolação do PowerShell
gh issue view 50 --jq '.[] | select(.state == "OPEN")'
```

Para listas, projete os campos depois de desserializar:

```powershell
gh issue list --state open --json number,title,labels |
  ConvertFrom-Json |
  ForEach-Object { "{0} {1}" -f $_.number, $_.title }
```

## Here-string para corpos multilinha

Use here-string de aspas simples (`@'…'@`) para corpos de issue, PR e comentários. Ela é literal: não interpola `$`, crases nem escapes. O `@'` e o `'@` precisam começar na coluna 1.

```powershell
$body = @'
Corpo com várias linhas.

- `$HOME` permanece literal
- Scope-Override: motivo explícito, quando aplicável
'@
gh issue comment 50 --body $body
```

Se precisar de interpolação, use `@"…"@` e escape o que for literal. Para textos curtos com acentos, grave o arquivo em UTF-8 sem BOM e passe `--body-file`.

## UTF-8 explícito

O console do Windows pode usar code page legado. Defina a saída e leia arquivos como UTF-8 para não gravar acentos quebrados:

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
chcp 65001 > $null
Get-Content .\docs\agents\issue-tracker.md -Encoding utf8
```

`Set-Content -Encoding utf8` grava BOM no PowerShell 5.1, e BOM atrapalha `grep`, `actionlint` e parsers estritos. Para arquivos consumidos por ferramentas, grave sem BOM:

```powershell
# PowerShell 7+
Set-Content .\body.md -Value $body -Encoding utf8NoBOM

# PowerShell 5.1
[System.IO.File]::WriteAllText(
  (Join-Path $PWD 'body.md'),
  $body,
  (New-Object System.Text.UTF8Encoding($false)))
```

Ao chamar ferramentas externas, defina `$env:PYTHONIOENCODING = 'utf-8'` quando aplicável. Não dependa do code page padrão para nomes de arquivo, saída de `git log` ou corpos de PR.

## Binários via `adb`

Não canalize binários por `adb shell` nem por pipes do PowerShell: CRLF e conversão de codificação corrompem imagens, bancos e áudio.

```powershell
# Leitura binária direta do aparelho para o disco local.
# cmd /c evita a redireção de texto do PowerShell, que corromperia o arquivo.
cmd /c "adb -s <serial> exec-out run-as br.com.voxlibris cat databases/voxlibris.db > voxlibris.db"

# Cópia de diretório do armazenamento compartilhado do app
adb -s <serial> pull /sdcard/Android/data/br.com.voxlibris/files/qa .\qa
```

Use `adb exec-out` (não `adb shell`) quando a saída precisar ser binária. Para texto, `adb shell` é aceitável. Em PowerShell 7+ a redireção `>` preserva bytes; em 5.1, use `cmd /c`.

## Remoção de caminho longo

`Remove-Item -Recurse` falha em árvores com caminhos acima de `MAX_PATH`, comum em `build/`, `.gradle/` e caches de teste. Use o `rmdir` do `cmd`, que aceita o prefixo `\\?\`:

```powershell
cmd /c rmdir /s /q "C:\caminho\muito\longo\build"
# Se ainda falhar, prefixe o caminho absoluto:
cmd /c rmdir /s /q "\\?\C:\caminho\muito\longo\build"
```

Confirme que o caminho pertence a artefatos gerados antes de remover; nunca aponte para `android/app/src`, `docs/` ou o próprio repositório.
