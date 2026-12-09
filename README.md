# Leilões em tempo real — Sistemas Distribuídos 2026/27

**Nível declarado: Completo** (B1–B7, I1–I4, C1–C2).

Java 17 ou superior, só biblioteca padrão, sem IDE. Todos os comandos são para
**PowerShell** e correm **a partir da raiz do projeto** (a pasta deste ficheiro).

## 1. Compilar

```powershell
javac --release 17 -encoding UTF-8 -d out (Get-ChildItem src -Recurse -Filter *.java).FullName
```

O `.FullName` é necessário no Windows PowerShell 5.1 (sem ele o `javac` recebe só o nome
dos ficheiros, sem a pasta). Alternativa opcional: `.\compilar.bat`, que também
compila para `out`.

Antes de abrir os clientes, em **cada** terminal do Windows: `chcp 65001`, para os
acentos dos artigos aparecerem bem.

## 2. Cenários de demonstração — um comando cada

Cada comando arranca sozinho o servidor, os clientes e a consola RMI (cada um no seu
processo), faz o cenário e confere cada passo com `[ok]` / `[FALHOU]`. Usa portos
próprios (TCP 5150, UDP 6150, RMI 5151) e um histórico temporário, por isso pode correr
com outro servidor ligado. Sai com código 0 se tudo passou.

| Cenário | Requisitos | Comando |
|---|---|---|
| Reinício e linha truncada | B7 | `java -cp out tp.sd2627.demo.Demonstracao reinicio` |
| Fecho automático, vencedor, recusa tardia | I1, I3, B6 | `java -cp out tp.sd2627.demo.Demonstracao fecho` |
| Servidor parado à hora de fecho | I4 | `java -cp out tp.sd2627.demo.Demonstracao parado` |
| Aviso perdido e recuperação | I1, I2 | `java -cp out tp.sd2627.demo.Demonstracao aviso-perdido` |
| Cancelamento pela consola RMI | C1 | `java -cp out tp.sd2627.demo.Demonstracao cancelamento` |
| Anti-sniping | C2 | `java -cp out tp.sd2627.demo.Demonstracao anti-sniping` |
| Os seis seguidos (~1 min) | | `java -cp out tp.sd2627.demo.Demonstracao todos` |

Testes de protocolo, concorrência e recuperação (B1, B2, B5, I2 e C1). O `Conformidade` e o
`TesteCargaTcp` precisam do servidor da secção 3 ligado no porto 5050. O `TesteCancelamento`
e o `TesteRecuperacao` não precisam de servidor. O `TesteCancelamento` chama o `Estado`
diretamente, sem usar RMI.

```powershell
cd conformidade; javac --release 17 -encoding UTF-8 Conformidade.java; java Conformidade localhost 5050; cd ..
java -cp out tp.sd2627.teste.TesteCargaTcp --clientes=200 --rondas=10
java -cp out tp.sd2627.teste.TesteCancelamento 100
java -cp out tp.sd2627.teste.TesteRecuperacao
```

Esperado: `9/9` e `21/21` no Conformidade; dois `PASSA` no teste de carga (200 clientes
TCP ao mesmo tempo: o mesmo mínimo dá 1 OK e 199 BAIXA; numa corrida, os `n` saem
1..k sem buracos); `PASSA` no cancelamento enquanto 100 threads licitam; e
`PASSA: recuperacao perante falhas` no teste de recuperação.

## 3. Correr à mão

| Processo | Comando |
|---|---|
| Servidor | `java "-Djava.net.preferIPv4Stack=true" -cp out tp.sd2627.servidor.Servidor` |
| Cliente | `java "-Djava.net.preferIPv4Stack=true" -cp out tp.sd2627.cliente.Cliente` |
| Consola de administração (RMI) | `java -cp out tp.sd2627.admin.ConsolaAdmin` |

Opções (todas `--nome=valor`, todas opcionais):

| Opção | Por omissão | Servidor | Cliente | Consola |
|---|---|:-:|:-:|:-:|
| `--porto` | 5050 | ✓ | ✓ | |
| `--host` | localhost | | ✓ | ✓ |
| `--historico` | historico.txt | ✓ | | |
| `--grupo` | 239.255.0.1 | ✓ | ✓ | |
| `--porto-udp` | 6060 | ✓ | ✓ | |
| `--interface` | loopback | ✓ | ✓ | |
| `--porto-rmi` | 5051 | ✓ | | ✓ |
| `--anti-sniping` (segundos, 0 desliga) | 30 | ✓ | | |
| `--descartar` (1 em cada N avisos) | 0 | | ✓ | |

**Porto UDP:** o 6060 é o valor por omissão do enunciado. Numa rede partilhada (por
exemplo no laboratório), escolham um porto vosso e usem o mesmo no servidor e nos
clientes, por exemplo `--porto-udp=6137`, para não receberem os avisos de outros grupos.

O cliente aceita os comandos do Anexo A e estes comandos locais: `/seguir <id>`
(acompanhar um leilão: estado atual e avisos seguintes), `/deixar <id>` e `/ajuda`.
A consola aceita `leiloes`, `sessoes`, `cancelar <id>` e `sair`.

Exemplo, em três terminais:

```
servidor:  java "-Djava.net.preferIPv4Stack=true" -cp out tp.sd2627.servidor.Servidor
ana:       REGISTAR ana segredo1 · LOGIN ana segredo1 · CRIAR 100 5 300 Relógio de bolso
rui:       REGISTAR rui segredo2 · LOGIN rui segredo2 · /seguir 1 · LICITAR 1 105
```

Atenção ao anti-sniping (30 s por omissão): uma licitação num leilão com menos de 30 s
pela frente adia o fecho. Para ver o fecho à hora original com leilões curtos, arrancar o
servidor com `--anti-sniping=0`.

Para começar do zero: parar o servidor e apagar `historico.txt`.

## 4. Organização do código

```
src/tp/sd2627/
├── dominio/       Estado (a região crítica), Reposicao (arranque), Leilao, Utilizador, ICanalAvisos
├── persistencia/  Historico (formato), IGestorFicheiros (contrato), FicheiroTexto
├── protocolo/     Protocolo (validação do Anexo A), LeitorLinhas, ErroPedido
├── servidor/      Servidor (main), Atendedor (uma ligação), FechoAutomatico
├── avisos/        Aviso (formato), PublicadorAvisos (multicast), Multicast
├── cliente/       Cliente (main), OuvinteAvisos, Acompanhamento, PedidoEstado
├── admin/         IAdminServico (interface RMI), AdminRemoto, RegistoAdmin, ConsolaAdmin (main)
├── comum/         Opcoes (--nome=valor), Consola (UTF-8)
├── teste/         TesteCargaTcp, TesteCancelamento, TesteRecuperacao, ApoioTestes (contas comuns)
└── demo/          Demonstracao (um comando por cenário), Processo, Ator
```

As decisões de desenho, o formato do histórico e dos avisos, o comando `ESTADO` e as
operações RMI estão descritos no [relatório](trabalho_sd.pdf).
