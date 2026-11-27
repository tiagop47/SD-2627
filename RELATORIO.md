# Leilões em tempo real

**Sistemas Distribuídos · LEI/LSIRC · 2026/2027**

**Autores** — [Nome e número de aluno]

**Nível declarado** — Completo

## 1. Concorrência entre pedidos e cancelamentos

Com vários clientes ligados, duas licitações podem partir do mesmo melhor valor. O servidor atende cada ligação numa thread de uma pool dinâmica, mas a decisão sobre cada licitação é tomada em `Estado.licitar`, em `dominio/Estado.java`. Dentro do mesmo monitor, o método verifica o prazo e o valor mínimo, atribui o número de ordem, grava a licitação e atualiza a memória. Só depois de o método terminar é que o `Atendedor` envia `OK n=<n>`. O ensaio com 20 clientes a oferecer o mesmo mínimo obteve uma aceitação e 19 respostas `BAIXA`.

A consola RMI e a tarefa de fecho usam o mesmo `Estado`. Se a licitação entrar primeiro no monitor, fica gravada e conta, mesmo que o cancelamento aconteça a seguir. Se o cancelamento entrar primeiro, a licitação recebe `FECHADO`. O leilão cancelado conserva o melhor valor e a contagem e fica com `vencedor=-`.

## 2. Delimitação TCP e sessões

O leitor de pedidos distingue LF de CRLF e limita o tamanho acumulado. Um CR isolado fica no conteúdo da linha. Esta decisão evita a interpretação de um CR isolado como fim de comando pelo `BufferedReader.readLine()`. O verificador do Moodle passou 30/30. Num ensaio adicional, o servidor executou um `REGISTAR` seguido de EOF sem LF. O pedido incompleto não devia produzir um registo.

A sessão fica no atendedor de cada ligação e termina com a ligação. Um utilizador pode ter várias sessões em simultâneo. A lista administrativa apresenta uma entrada por utilizador com pelo menos uma sessão ativa. O histórico guarda o resumo SHA-256 da palavra-passe em hexadecimal.

## 3. Avisos perdidos e recuperação

UDP pode perder ou reordenar datagramas. Para detetar lacunas, cada leilão tem uma sequência própria. O servidor usa um grupo multicast para todos os leilões, por omissão `239.255.0.1:6060`. Cada aviso é texto UTF-8 num datagrama sem LF:

```text
LICITACAO id=<id> seq=<s> valor=<valor> utilizador=<nome> restante=<segundos> prolongado=<0|1>
FECHO id=<id> seq=<s> vencedor=<nome ou -> valor=<melhor>
CANCELADO id=<id> seq=<s>
```

Quando começa a seguir um leilão ou deteta um salto, o cliente pede `ESTADO <id>` numa ligação TCP separada da do teclado. O servidor devolve `OK seq=<s> <registo>`, com ambos os campos lidos sob o mesmo monitor. O pedido dispensa sessão e pode devolver `SINTAXE`, `VALOR` ou `INEXISTENTE`. O cliente ignora avisos já cobertos pela sequência recebida. A opção `--descartar=N` permite simular a perda de um aviso em cada N.

Uma perda só se torna visível quando chega uma sequência posterior do mesmo leilão. Num segundo ensaio, depois de uma consulta TCP falhar, o cliente adiou a repetição enquanto chegavam avisos de outro leilão. Recuperou quando esse tráfego parou.

## 4. Prazos e recuperação após reinício

O relógio do servidor decide se a licitação ainda é válida. A tarefa de fecho volta a ler o prazo corrente a cada verificação e começa a fazê-lo no arranque, para tratar também os leilões vencidos durante a paragem. Uma licitação aceite na janela de anti-sniping pode adiar o fecho para a hora corrente mais a duração da janela. A prorrogação vai no aviso da própria licitação com `prolongado=1`.

O histórico acrescenta linhas UTF-8 terminadas em LF:

```text
REG <utilizador> <resumoSHA256>
LEI <id> <criador> <base> <incremento> <horaFecho> <artigo>
LIC <id> <n> <valor> <utilizador> <horaFecho>
FEC <id>
CAN <id>
```

Gravar o prazo absoluto, em milissegundos desde a época Unix, permite retomar o tempo que faltava. A linha `LIC` guarda o prazo após a licitação, incluindo uma eventual prorrogação. No arranque, o servidor corta a última linha sem LF antes de acrescentar novas linhas e repõe os eventos completos pela ordem do ficheiro. O cenário com cauda truncada confirmou a reposição após reinício.

O `flush()` precede o `OK`. Uma queda do sistema operativo pode causar perda de dados ainda em cache. Se cair apenas a ligação depois da gravação, o cliente pode ficar sem confirmação de que a licitação foi aceite.

## 5. Administração e validação

O servidor cria o registry RMI no próprio processo, no porto 5051 por omissão. A consola obtém o stub `admin` e chama `listarLeiloes()`, `listarSessoes()` ou `cancelar(id)`. As duas primeiras operações devolvem listas. O cancelamento regressa após gravar `CAN` e pode devolver `INEXISTENTE`, `FECHADO` ou `INTERNO`. Uma falha da comunicação pode surgir como `RemoteException`, incluindo quando o cancelamento foi aplicado e a resposta se perdeu.

Os seis cenários do nível Completo passaram 65/65 verificações, incluindo o fecho, o reinício, a recuperação, o cancelamento e o anti-sniping. O teste de cancelamento concorrente passou com 100 threads. O ensaio TCP com 200 clientes e dez rondas excedeu 35 segundos em duas tentativas antes de começar a licitar. A barreira do teste não tem prazo, pelo que uma falha de preparação de um cliente pode deixar os restantes à espera. A causa inicial ficou por confirmar.

**Referências** — Ricardo Costa, *Leilões em tempo real*, enunciado e Anexo A. Guiões PL01–PL05 e slides T03, T05 e T06.
