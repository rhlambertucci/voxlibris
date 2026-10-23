# Roteiro físico — carro parado e retomada

Complemento dos ensaios de duração. O APK funciona sozinho no S24 FE; o computador só será necessário depois, para coletar os logs. Este roteiro não é uma afirmação de que os testes passaram.

## Bluetooth real

1. Com o carro parado, pare qualquer sessão anterior no protótipo. Mantenha Wi-Fi e dados móveis desligados. Conecte o S24 FE ao Bluetooth de mídia do carro e confirme no aparelho que a saída selecionada é o carro. Não é Android Auto.
2. Abra **VoxLibris • Ensaio**, selecione Alex e toque **Ensaio curto**. Aguarde a síntese e confira que a voz sai apenas pelo carro. Apague a tela e experimente pausar/retomar pelos controles disponíveis no carro; anote controles que não funcionem.
3. Para testar interrupções sem o áudio terminar em 32 segundos, inicie **30 min · referência 1,15** e encerre manualmente depois das verificações. Esta execução de interrupções será registrada como parcial, separada da execução contínua de 30 min.
4. Durante a fala, desconecte o Bluetooth. Observe se a voz para e se há qualquer trecho indevido pelo alto-falante do telefone. Reconecte e aguarde: **não deve retomar sozinha**. Use Retomar e confira se o conteúdo continua do ponto esperado, sem salto inaudível.
5. Com narração ativa, teste uma ligação/interrupção real, se houver outro telefone disponível. Depois de terminar, aguarde: deve continuar pausada. Retome manualmente. Diga se houve áudio sobre a ligação, avanço de texto durante a pausa, repetição ou perda.
6. Encerre a sessão antes de guardar/desconectar o aparelho. Reconecte por USB ao computador para coleta. Os registros informam foco de áudio, saída, pausas, retomadas e posição; a ausência perceptível de vazamento pelo alto-falante depende também do seu relato.

## Dez minutos em 2×

Executar como sessão própria, sem fazer ligações/desconexões durante os dez minutos. Escolher **10 min · reprodução 2×**: síntese 1,00 e reprodução 2×, sem multiplicar a preferência 1,15. Pode ser no carro parado, desde que a condição seja anotada. Apagar a tela, aguardar o término automático e relatar compreensão, pausas por falta de áudio e desconforto. O leitor não precisa preferir 2× como ritmo pessoal.

## Ponto de leitura

Em sessão separada, pausar em um trecho reconhecível e anotar a última expressão ouvida. Retomar, depois encerrar/reabrir e usar **Retomar ponto salvo após reabrir**. Para morte do processo, combinar o momento com o agente, que pode encerrar somente o processo do protótipo por USB. A amostragem pode repetir cerca de dois segundos; salto ou perda precisam ser relatados. Não confundir a posição sintetizada/fila com a posição realmente ouvida.

Registrar o que aconteceu em cada cenário; um “funcionou” geral não substitui os resultados de desconexão, ligação, reconexão, controles e retomada.
