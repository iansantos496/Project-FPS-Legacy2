# Project FPS Legacy

Mod de otimização para Minecraft Java **1.21.11**, Fabric e Java 21. O projeto é desenvolvido com foco em computadores modestos e precisa preservar a estabilidade do jogo e a integridade dos mundos.

## Estado do projeto

**Fase 0.1.0-dev — Core + Diagnostics (fundação inicial).**

Implementado nesta etapa:

- Inicialização client-side do mod.
- Medição do ciclo de renderização por quadro, usando um Mixin restrito ao método `MinecraftClient.render(boolean)`.
- Janela circular limitada a 1.200 quadros; nenhuma lista cresce indefinidamente.
- FPS médio calculado pela duração média dos quadros.
- 1% Low calculado como a média do frametime dos 1% quadros mais lentos, convertida para FPS.
- Frametime médio, P95 e P99.
- Medição de duração dos ticks do cliente e do servidor integrado, quando presente.
- Leitura sob demanda de heap, memória não-heap, pools de buffers, Garbage Collector e informações de CPU disponíveis na JVM.
- Comandos client-side para consultar e zerar as métricas.

Ainda não implementado: overlay visual, exportação de relatórios, otimizadores de renderização, scheduler de tarefas ou alterações no comportamento vanilla.

## Comandos

- `/fpslegacy status` — mostra o resumo das métricas coletadas.
- `/fpslegacy reset` — limpa as janelas de amostras.
- `/fpslegacy help` — mostra os comandos disponíveis.

Os comandos são client-side e não precisam ser digitados no chat de um servidor remoto. Eles não enviam dados para servidores externos.

## Métricas e interpretação

O tempo de quadro é a duração de parede entre a entrada e a saída do método principal de renderização do cliente. Ele representa o tempo do ciclo observado pelo cliente, não uma medição isolada de uso da GPU. Em configurações com llvmpipe, a renderização por software também consome CPU, portanto o tempo observado pode refletir a concorrência entre o jogo e o renderizador por software.

A janela de renderização e as janelas de tick armazenam no máximo 1.200 amostras cada. As métricas são calculadas a partir dessas amostras recentes. A coleta de memória/CPU ocorre apenas quando o relatório é solicitado, reduzindo trabalho recorrente.

`1% Low` não é o menor FPS instantâneo: é o inverso da média do frametime do 1% de quadros mais lentos. P95 e P99 são percentis de frametime; valores menores são melhores.

CPU e buffers nativos podem não estar disponíveis em todas as JVMs. Um valor `N/D` significa que a JVM não forneceu a métrica; não significa zero.

## Compilação

O workflow do GitHub Actions instala Java 21 e Gradle 9.2.1 e executa `gradle clean build`. O JAR de produção é publicado como artefato da execução.

Para compilar localmente, use uma instalação do Gradle 9.2.1 ou superior compatível com o plugin Loom 1.14 e execute:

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
- Não afirma ganhos de FPS: esta fase apenas mede e registra métricas.

O projeto deve ser validado por compilação e teste real no Minecraft antes de ser considerado funcionalmente confirmado.
