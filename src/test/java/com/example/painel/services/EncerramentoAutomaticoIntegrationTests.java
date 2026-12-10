package com.example.painel.services;

import com.example.painel.entinty.ChamadaPainel;
import com.example.painel.entinty.Paciente;
import com.example.painel.enums.Risco;
import com.example.painel.enums.TipoAtendimento;
import com.example.painel.enums.TipoStatus;
import com.example.painel.repository.ChamadaPainelRepository;
import com.example.painel.repository.ConsultorioRepository;
import com.example.painel.repository.PacienteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

// BE-09: paciente parado além do limite é encerrado e anonimizado no banco, inclusive no painel.
@SpringBootTest(properties = "pacientes.encerramento-automatico.horas=24")
@ActiveProfiles("test")
class EncerramentoAutomaticoIntegrationTests {

    @Autowired EncerramentoAutomaticoRotina rotina;
    @Autowired PacienteService pacienteService;
    @Autowired PacienteRepository pacienteRepository;
    @Autowired ChamadaPainelRepository chamadaPainelRepository;
    @Autowired ConsultorioRepository consultorioRepository;
    @Autowired Clock clock;

    @BeforeEach
    void limpar() {
        chamadaPainelRepository.deleteAll();
        pacienteRepository.deleteAll();
        consultorioRepository.deleteAll();
    }

    @Test
    void paradoAlemDoLimiteViraDesistenciaAnonimaESaiDaFila() {
        Paciente naFila = paciente("Ana Esquecida", 30);
        Paciente chamado = paciente("Bruno Chamado", 30);
        pacienteService.chamarParaTriagem(chamado.getId());
        Paciente classificado = paciente("Carla Classificada", 30);
        pacienteService.chamarParaTriagem(classificado.getId());
        pacienteService.classificar(classificado.getId(), classificacao());
        Paciente recente = paciente("Davi Recente", 2);

        int encerrados = rotina.executar();

        assertThat(encerrados).isEqualTo(3);
        assertEncerradoEAnonimo(naFila.getId(), TipoStatus.AGUARDANDO_TRIAGEM);
        assertEncerradoEAnonimo(chamado.getId(), TipoStatus.CHAMADO);
        assertEncerradoEAnonimo(classificado.getId(), TipoStatus.AGUARDANDO_CONSULTA);

        assertThat(chamadaPainelRepository.findAll()).extracting(ChamadaPainel::getNomePaciente)
                .isNotEmpty().containsOnly("Paciente Anônimo");
        assertThat(pacienteService.listarAguardandoTriagem()).extracting(Paciente::getNome).containsExactly("Davi Recente");
        assertThat(pacienteService.listarFilaMedica()).isEmpty();

        Paciente aindaNaFila = pacienteRepository.findById(recente.getId()).orElseThrow();
        assertThat(aindaNaFila.getStatus()).isEqualTo(TipoStatus.AGUARDANDO_TRIAGEM);
        assertThat(aindaNaFila.getCpf()).isEqualTo("123.456.789-00");
    }

    @Test
    void naoMexeEmQuemJaSaiuDoFluxo() {
        Paciente desistiu = paciente("Elisa Saiu", 30);
        pacienteService.registrarDesistencia(desistiu.getId());
        LocalDateTime saidaOriginal = pacienteRepository.findById(desistiu.getId()).orElseThrow().getAtendimentoFinalizadoAt();

        assertThat(rotina.executar()).isZero();
        assertThat(pacienteRepository.findById(desistiu.getId()).orElseThrow().getAtendimentoFinalizadoAt())
                .isEqualTo(saidaOriginal);
    }

    private Paciente paciente(String nome, int horasDesdeAChegada) {
        Paciente novo = new Paciente();
        novo.setNome(nome);
        novo.setCpf("123.456.789-00");
        novo.setTriageNotes("Notas de " + nome);
        Paciente salvo = pacienteService.criar(novo);
        salvo.setChegadaAt(LocalDateTime.now(clock).minusHours(horasDesdeAChegada));
        return pacienteRepository.save(salvo);
    }

    private static Paciente classificacao() {
        Paciente dados = new Paciente();
        dados.setRisco(Risco.VERDE);
        dados.setTipo(TipoAtendimento.CLINICO);
        dados.setTriageNotes("Notas da classificação");
        return dados;
    }

    private void assertEncerradoEAnonimo(Long id, TipoStatus etapa) {
        Paciente p = pacienteRepository.findById(id).orElseThrow();
        assertThat(p.getStatus()).isEqualTo(TipoStatus.DESISTENCIA);
        assertThat(p.getEtapaDesistencia()).isEqualTo(etapa);
        assertThat(p.getNome()).isEqualTo("Paciente Anônimo");
        assertThat(p.getCpf()).isEqualTo("000.000.000-00");
        assertThat(p.getTriageNotes()).isNull();
        assertThat(p.getAtendimentoFinalizadoAt()).isNotNull();
    }
}
