# Project FPS Legacy

Mod de otimização para Minecraft Java **1.21.11**, Fabric e Java 21. O projeto é desenvolvido com foco em computadores modestos e precisa preservar a estabilidade do jogo e a integridade dos mundos.

## Estado do projeto

**Fase 0.2.0-dev — Core + Diagnostics + Scheduler foundation.**

Implementado:

- Inicialização client-side do mod.
- Medição do ciclo de renderização por quadro, usando um Mixin restrito ao método `MinecraftClient.render(boolean)`.
- Janela circular limitada a 1.200 quadros; nenhuma lista cresce indefinidamente.
- FPS médio, 1% Low pela média do frametime dos 1% quadros mais lentos, frametime médio, P95 e P99.
- Medição de duração dos ticks do cliente e do servidor integrado, quando presente.
- Leitura sob demanda de heap, memória não-heap, pools de buffers, Garbage Collector e informações de CPU disponíveis na JVM.
- Task Scheduler com um trabalhador configurado, criação preguiçosa da thread, prioridades HIGH/NORMAL/LOW e FIFO dentro de cada prioridade.
- Limite explícito de 64 tarefas pendentes; a fila é protegida por semáforo para não crescer indefinidamente.
- Cancelamento por `Future`, contadores de execução/falha/rejeição/cancelamento e tempo médio de execução.
- Encerramento do Scheduler no evento de desligamento do cliente.
- Comandos client-side para consultar métricas e estado do Scheduler.

**Importante:** o Scheduler é apenas infraestrutura nesta fase. Nenhuma tarefa de otimização do mundo, renderização ou gameplay é enviada a ele ainda. Portanto, esta versão não afirma ganhos de FPS.

## Comandos

- `/fpslegacy status` — mostra as métricas e o estado do Scheduler.
- `/fpslegacy reset` — limpa as janelas de amostras de diagnóstico.
- `/fpslegacy scheduler status` — mostra detalhes do Scheduler.
- `/fpslegacy help` — mostra os comandos disponíveis.

Os comandos são client-side e não precisam ser digitados no chat de um servidor remoto. Eles não enviam dados para servidores externos.

## Regras obrigatórias para tarefas paralelas

Tarefas em segundo plano devem receber apenas dados imutáveis capturados em uma thread segura. Elas não podem consultar nem modificar diretamente o mundo, entidades, blocos, estado do cliente ou objetos de renderização. Resultados precisam ser validados antes de serem aplicados na thread apropriada do Minecraft.

Prioridades ordenam apenas as tarefas do próprio mod; não preemptam nem substituem a agenda interna do Minecraft. O limite de fila controla tarefas aguardando execução, não as tarefas já em andamento.

## Métricas e interpretação

O tempo de quadro é a duração de parede entre a entrada e a saída do método principal de renderização do cliente. Ele representa o tempo do ciclo observado pelo cliente, não uma medição isolada de uso da GPU. Em configurações com llvmpipe, a renderização por software também consome CPU, portanto o tempo observado pode refletir a concorrência entre o jogo e o renderizador por software.

A janela de renderização e as janelas de tick armazenam no máximo 1.200 amostras cada. As métricas são calculadas a partir dessas amostras recentes. A coleta de memória/CPU ocorre apenas quando o relatório é solicitado, reduzindo trabalho recorrente.

`1% Low` não é o menor FPS instantâneo: é o inverso da média do frametime do 1% de quadros mais lentos. Com poucas amostras, esse indicador pode variar muito. P95 e P99 são percentis de frametime; valores menores são melhores.

CPU e buffers nativos podem não estar disponíveis em todas as JVMs. Um valor `N/D` significa que a JVM não forneceu a métrica; não significa zero.

## Compilação

O workflow do GitHub Actions instala Java 21 e Gradle 9.2.1 e executa `gradle clean build`. O JAR remapeado é publicado como artefato da execução.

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
- Não afirma ganhos de FPS: o Scheduler ainda não está integrado a tarefas de gameplay.
