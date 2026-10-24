# Bancada física — Galaxy S24 FE

Gerado em 2026-10-23T22:10:30.753016-03:00.

- Modelo: SM-S721B
- Android: 16 (SDK 36)

## Primeiro áudio, sentença curta de 15–20 palavras

- Frio (motor descarregado): mediana 4784.7 ms em 3 tentativas
- Quente (motor carregado): mediana 3090.1 ms em 3 tentativas

## Preparação

| Rótulo | Áudio preparado | Parede | RTF total | RTF mediana | RTF máx | PSS pico | PSS após liberar |
|---|---|---|---|---|---|---|---|
| smoke | 1.3 min | 155 s | 2.054 | 2.057 | 2.077 | 661 MiB | 388 MiB |
| 5min | 5.3 min | 274 s | 0.870 | 0.746 | 1.99 | 760 MiB | 390 MiB |
| chapter | 10.2 min | 1306 s | 2.128 | 0.773 | 16.711 | 860 MiB | 381 MiB |
| 30min | 30.0 min | 1450 s | 0.804 | 0.754 | 9.105 | 954 MiB | 108 MiB |

- Observação (prepare, chapter): Um trecho de 500,9 s inclui lacuna de 446,1 s na amostragem; causa não confirmada. Não usar como referência limpa de desempenho sustentado.

- Observação (prepare, 30min): O Android encerrou o serviço por inatividade e o Freecess congelou o processo após apagar a tela. A síntese retomou com o app visível e chegou ao alvo; não é aprovação do preparo em segundo plano.

- Observação (playback, 30min): Reprodução por duas passagens dos WAV preparados, sem carregar o motor; tela apagada após os primeiros segundos. Velocidade 2,0× do arquivo, sem calibração para a fala-base.

## Reprodução do áudio preparado

- smoke a 2.0×: 0.6 min, 0 faltas, 34732 ms de contrapressão (buffer cheio), PSS pico 397 MiB, motor na RAM no fim: não
- 30min a 2.0×: 30.0 min, 0 faltas, 1651878 ms de contrapressão (buffer cheio), PSS pico 74 MiB, motor na RAM no fim: não

## Limites da interpretação

- USB conectado: percentual de bateria não mede energia total nem autonomia.
- Preparação usa speed nominal 1,15 do Kokoro; isso não equivale a 1,15× real calibrado.
- O rótulo chapter corresponde a uma meta de 10 minutos sobre o corpus cíclico, não a um capítulo completo.
- Reprodução usa 2,0× sobre o arquivo preparado. A velocidade relativa à síntese 1,0× depende da velocidade real desse arquivo.
- O orquestrador reinicia o processo antes da reprodução. O teste demonstra reprodução sem motor; a liberação no processo de síntese é documentada separadamente pelo prepare_end.
- PSS no S24 FE não comprova compatibilidade com aparelhos de 4 GB de RAM.
- Frequência instantânea baixa e temperatura alta, isoladamente, não comprovam throttling.
- physical_audibility_verified permanece false; aceite auditivo continua manual.
