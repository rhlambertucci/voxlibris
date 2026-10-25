# Recomendações com perfil fictício — protótipo descartável

Ticket: [Validar qualidade das recomendações com perfil fictício](https://github.com/rhlambertucci/voxlibris/issues/22).
Branch: prototype/recommendation-quality; base 3d928cb31215a4396a0f6be9ea8c28712d52a5b5. Sem PR, merge ou produção.

## Estado

Ensaio autorizado e realizado em 25/10/2026: um pedido concluído; sessão revogada. Utilidade e pertinência confirmadas pelo leitor; cada sugestão precisa de informações mínimas de conteúdo, ao menos uma sinopse sem spoilers adequada ao perfil. Ver RESULTS.md e RESPONSE.md. Aceite final e encerramento autorizados pelo leitor em 25/10/2026.

## Rodada proposta

- Login conduzido pelo leitor, registro próprio VoxLibris e catálogo autenticado.
- Exatamente um pedido a GPT-6-Luna, texto integral em REQUEST.txt, incorporado literalmente no APK.
- Perfil/acervo/histórico inteiramente fictícios; sem arquivos do livro, trechos ou dados pessoais de leitura. SIWC envolve a conta real.
- Confirmar créditos para apps desativados antes do envio. Consumo da franquia depende de autorização nesta sessão. Sem estimativa confiável de tokens; 700 palavras é orientação, sem teto garantido de saída.
- Sem retry automático, fallback pago, segundo pedido ou troca de modelo. Ausência do modelo, erro ou cobrança adicional interrompe a rodada.
- Pacote separado org.voxlibris.recommendationlab, cofre e guarda próprios. Não copiar credenciais nem limpar dados do ensaio anterior.

## Evidências e avaliação

Guardar resposta bruta e consumo em getExternalFilesDir(null)/recommendation-result.json, sem tokens. Não coletar cofre ou telas de autenticação. store:false não comprova ausência de retenção/treinamento.
Verificar título, autoria e edição PT-BR em editoras, bibliotecas ou catálogos identificáveis, registrando fonte e data. Existência da obra não comprova adequação, disponibilidade ou ausência de conteúdo sensível.
Candidatos sem confirmação ficam fora da lista principal; conservar resposta bruta e motivo da exclusão. Sem novo pedido para completar.
Conferir divisão três próximas/duas de ampliação (ou menos com motivo), restrições, exclusões, prioridade declarada sobre abandono, ausência de spoilers e alegações infundadas.
Mostrar resposta, verificações e limites ao leitor: utilidade para este perfil, ampliação pertinente e suficiência para a primeira versão exigem parecer dele. Fechamento somente após aprovação humana.

## Construção

powershell -ExecutionPolicy Bypass -File prototypes/recommendation-quality/build.ps1

Java descartável, protocolo SIWC reaproveitado, endpoints e permissões preservados. Instalar/login somente após autorização. Ao final, revogar sessão e apagar tokens conservando guarda contra repetição.
