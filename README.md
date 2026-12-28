# Project FPS Legacy

Mod de otimização para Minecraft Java **1.21.11**, Fabric e Java 21. O projeto é desenvolvido com foco em computadores modestos e precisa preservar a estabilidade do jogo e a integridade dos mundos.

## Estado do projeto

**Fase 0.4.0-dev — Core + Diagnostics + Scheduler + Cache + Visibility Telemetry.**

Implementado:

- Diagnósticos de FPS, frametime, 1% Low, P95/P99, ticks, heap/GC/CPU.
- Task Scheduler com um trabalhador conservador, fila limitada, prioridades, cancelamento e métricas.
- Cache LRU limitado e cache assíncrono com deduplicação de trabalhos e invalidação por geração.
- Telemetria opt-in das decisões de `Frustum.isVisible(Box)` do Minecraft.
- Janela circular de no máximo 1.200 quadros para as métricas de visibilidade.
- Contagem de consultas, resultados visíveis, resultados rejeitados pelo frustum, média por quadro e taxa de rejeição.
- Quatro testes JUnit para agregação, limite da janela, quadros sem consultas e validação de contadores.

**Importante:** esta fase mede o comportamento do frustum vanilla; ainda não implementa uma regra própria que suprima renderização ou entidades. Nenhum ganho de FPS é alegado.

## Comandos

- `/fpslegacy status` — mostra métricas gerais, Scheduler e telemetria de visibilidade.
- `/fpslegacy reset` — limpa as amostras dos diagnósticos e da telemetria de visibilidade.
- `/fpslegacy scheduler status` — mostra detalhes do Scheduler.
- `/fpslegacy visibility on` — ativa a telemetria de frustum.
- `/fpslegacy visibility off` — desativa a telemetria de frustum.
- `/fpslegacy visibility status` — mostra o estado e as amostras de visibilidade.
- `/fpslegacy visibility reset` — limpa apenas o histórico de visibilidade.
- `/fpslegacy help` — mostra os comandos disponíveis.

A telemetria de visibilidade fica desativada por padrão. Quando ativada, conta somente chamadas `Frustum.isVisible(Box)` executadas na thread que iniciou o ciclo de renderização observado. Chamadas em outras threads são ignoradas. O contador não altera o retorno do método vanilla e não adiciona chamadas extras ao frustum.

## Regras obrigatórias para tarefas paralelas e cache

Tarefas em segundo plano devem receber apenas dados imutáveis capturados em uma thread segura. Elas não podem consultar nem modificar diretamente o mundo, entidades, blocos, estado do cliente ou objetos de renderização. Resultados precisam ser validados antes de serem aplicados na thread apropriada do Minecraft.

As chaves de cache devem representar todos os dados que influenciam o resultado, incluindo a geração da sessão/mundo e revisões dos dados relevantes. Os valores armazenados devem ser compactos e imutáveis. A capacidade limita a quantidade de entradas, não estima bytes ocupados por cada objeto.

Prioridades ordenam apenas as tarefas do próprio mod; não preemptam nem substituem a agenda interna do Minecraft. O limite de fila controla tarefas aguardando execução, não as tarefas já em andamento.

## Métricas e interpretação

O tempo de quadro é a duração de parede entre a entrada e a saída do método principal de renderização do cliente. Ele representa o tempo do ciclo observado pelo cliente, não uma medição isolada de uso da GPU. Em configurações com llvmpipe, a renderização por software também consome CPU, portanto o tempo observado pode refletir a concorrência entre o jogo e o renderizador por software.

A janela de renderização e as janelas de tick armazenam no máximo 1.200 amostras cada. As métricas são calculadas a partir dessas amostras recentes. A coleta de memória/CPU ocorre apenas quando o relatório é solicitado.

`1% Low` é o inverso da média do frametime dos 1% quadros mais lentos. Com poucas amostras, esse indicador pode variar bastante. P95 e P99 são percentis de frametime; valores menores são melhores.

A taxa de rejeição de frustum é a proporção de consultas `isVisible(Box)` que retornaram `false`, não a proporção de entidades ou chunks que não foram desenhados. O método pode ser chamado por diferentes sistemas do cliente. Não use esse valor isoladamente para estimar o custo total de renderização.

## Compilação e testes

O workflow do GitHub Actions instala Java 21 e Gradle 9.2.1 e executa `gradle clean build`, incluindo a suíte JUnit.

Para compilar localmente, use Gradle 9.2.1 ou superior compatível com o plugin Loom 1.14 e execute:

```bash
gradle clean build
```

O JAR remapeado fica em `build/libs/`.

## Compatibilidade e limites

- Minecraft 1.21.11; Fabric; Java 21.
- Client-only nesta fase.
- Não exige Sodium.
- Não exige Vulkan nem OpenGL 3.3+.
- Não altera folhas, água, transparência, iluminação, partículas, entidades ou chunks.
- Não realiza chamadas OpenGL em threads secundárias.
- Não afirma ganhos de FPS: a telemetria de visibilidade apenas observa decisões vanilla.
