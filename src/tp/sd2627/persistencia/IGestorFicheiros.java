package tp.sd2627.persistencia;

import java.io.IOException;
import java.util.List;

/**
 * O contrato de gestão de ficheiros: de onde vêm e para onde vão as linhas do histórico.
 *
 * Este é um contrato (uma interface) — não uma implementação. Quem lê e quem escreve o
 * histórico (o Historico) fala só com este tipo, nunca com java.nio.file. Isso dá três
 * coisas boas, e é o motivo de esta classe existir:
 *
 *   1. O disco está isolado num sítio só (a implementação FicheiroTexto);
 *   2. Em testes troca-se por algo em memória sem mudar uma linha do resto do código;
 *   3. A responsabilidade fica clara: este pacote sabe DOS bytes, o Historico sabe DO
 *      formato das linhas, o Estado sabe DOS eventos (regra de uma responsabilidade).
 *
 * Nada aqui sabe o que é um "REG" ou um utilizador: recebe e devolve linhas de texto.
 */
public interface IGestorFicheiros extends AutoCloseable {

    /**
     * Devolve todas as linhas já gravadas, por ordem. Se o ficheiro não existir,
     * devolve lista vazia (a primeira execução não tem histórico).
     */
    List<String> lerTudo() throws IOException;

    /**
     * Acrescenta uma linha ao fim do ficheiro e entrega-a ao sistema operativo antes de
     * regressar (flush). É isto que permite ao servidor responder OK ao cliente só
     * depois de a escrita estar feita.
     */
    void acrescentar(String linha) throws IOException;

    /** Fecha o que estiver aberto (tenta com recursos em testes). */
    @Override
    void close() throws IOException;
}
