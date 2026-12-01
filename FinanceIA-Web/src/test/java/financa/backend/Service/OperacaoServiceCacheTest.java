package financa.backend.Service;

import com.github.benmanes.caffeine.cache.Caffeine;
import financa.backend.DTO.OperacaoDTO;
import financa.backend.Model.*;
import financa.backend.Repository.ExtratoRepository;
import financa.backend.Repository.OperacaoRepository;
import financa.backend.Repository.SaldoRepository;
import financa.backend.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(
        classes = {
                OperacaoService.class,
                OperacaoServiceCacheTest.TestConfig.class
        }
)
public class OperacaoServiceCacheTest {

    @Configuration
    @EnableCaching
    static class TestConfig {
        @Bean
        OperacaoRepository operacaoRepository(){
            return mock(OperacaoRepository.class);
        }

        @Bean
        ExtratoRepository extratoRepository(){
            return mock(ExtratoRepository.class);
        }

        @Bean
        SaldoRepository saldoRepository(){
            return mock(SaldoRepository.class);
        }

        @Bean
        UserRepository userRepository(){
            return mock(UserRepository.class);
        }

        @Bean
        CacheManager cacheManager(){
            CaffeineCacheManager manager = new CaffeineCacheManager(
                    "operacoes",
                    "operacoesPorNome",
                    "extratos",
                    "extratosPorNome",
                    "dashboard"
            );

            manager.setCaffeine(
                    Caffeine.newBuilder()
                            .maximumSize(1000)
                            .expireAfterWrite(2, TimeUnit.MINUTES)
            );

            return manager;
        }
    }

    @Autowired
    private OperacaoService operacaoService;

    @Autowired
    private OperacaoRepository operacaoRepository;

    @Autowired
    private ExtratoRepository extratoRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void cleanCache(){
        cacheManager.getCacheNames().forEach(e -> cacheManager.getCache(e).clear());
        reset(operacaoRepository, extratoRepository, userRepository);
    }

    JwtAuthenticationToken criarToken(String id){
        Jwt jwt = Jwt.withTokenValue("token-"+id).header("alg","nome")
                .subject(id).build();
        return new JwtAuthenticationToken(jwt);
    }

    @Test
    void deveUtilizarCacheQuandoConsultarMesmoExtratoDuasVezes() {

        JwtAuthenticationToken jwt = criarToken("1");

        Users user = mock(Users.class);
        Extrato extrato = mock(Extrato.class);
        Operacao operacao = mock(Operacao.class);

        when(userRepository.findById(1))
                .thenReturn(Optional.of(user));

        when(extratoRepository.findByNomeAndUserOrderByDateDesc(
                anyString(), any(Users.class)))
                .thenReturn(List.of(extrato));

        when(operacaoRepository.findByExtrato(extrato))
                .thenReturn(List.of(operacao));

        List<Operacao> primeiraConsulta =
                operacaoService.listAll(jwt, "Janeiro / 2026");

        List<Operacao> segundaConsulta =
                operacaoService.listAll(jwt, "Janeiro / 2026");

        assertSame(primeiraConsulta, segundaConsulta);

        verify(userRepository, times(1)).findById(1);
        verify(extratoRepository, times(1))
                .findByNomeAndUserOrderByDateDesc(
                        "Janeiro / 2026", user);

        verify(operacaoRepository, times(1))
                .findByExtrato(extrato);
    }

    @Test
    void deveConsultarNovamenteQuandoNomeDoExtratoForDiferente() {

        JwtAuthenticationToken jwt = criarToken("1");

        Users user = mock(Users.class);
        Extrato extrato = mock(Extrato.class);

        when(userRepository.findById(1))
                .thenReturn(Optional.of(user));

        when(extratoRepository.findByNomeAndUserOrderByDateDesc(
                anyString(), any(Users.class)))
                .thenReturn(List.of(extrato));

        when(operacaoRepository.findByExtrato(any(Extrato.class)))
                .thenReturn(List.of());

        operacaoService.listAll(jwt, "Janeiro / 2026");
        operacaoService.listAll(jwt, "Fevereiro / 2026");

        verify(userRepository, times(2)).findById(1);
        verify(operacaoRepository, times(2))
                .findByExtrato(any(Extrato.class));
    }

    @Test
    void naoDeveCompartilharCacheEntreUsuarios() {

        JwtAuthenticationToken jwtUsuario1 = criarToken("1");
        JwtAuthenticationToken jwtUsuario2 = criarToken("2");

        Users usuario1 = mock(Users.class);
        Users usuario2 = mock(Users.class);

        Extrato extrato = mock(Extrato.class);

        when(userRepository.findById(1))
                .thenReturn(Optional.of(usuario1));

        when(userRepository.findById(2))
                .thenReturn(Optional.of(usuario2));

        when(extratoRepository.findByNomeAndUserOrderByDateDesc(
                anyString(), any(Users.class)))
                .thenReturn(List.of(extrato));

        when(operacaoRepository.findByExtrato(any(Extrato.class)))
                .thenReturn(List.of());

        operacaoService.listAll(jwtUsuario1, "Janeiro / 2026");
        operacaoService.listAll(jwtUsuario2, "Janeiro / 2026");

        verify(userRepository, times(1)).findById(1);
        verify(userRepository, times(1)).findById(2);

        verify(operacaoRepository, times(2))
                .findByExtrato(any(Extrato.class));
    }

    @Test
    void deveInvalidarCacheAoCriarOperacao() {

        JwtAuthenticationToken jwt = criarToken("1");

        Users user = mock(Users.class);
        Saldo saldo = mock(Saldo.class);
        Extrato extrato = mock(Extrato.class);

        String chave = "1:Janeiro / 2026";

        // Preenche os caches simulando consultas anteriores.
        cacheManager.getCache("operacoes")
                .put(chave, List.of(mock(Operacao.class)));

        cacheManager.getCache("operacoesPorNome")
                .put("1:Aluguel:Janeiro / 2026", mock(Operacao.class));

        cacheManager.getCache("extratos")
                .put("1", List.of(extrato));

        cacheManager.getCache("extratosPorNome")
                .put("1:Janeiro / 2026", extrato);

        cacheManager.getCache("dashboard")
                .put("1", "dados antigos");

        // Configura os mocks.
        when(userRepository.findById(1))
                .thenReturn(Optional.of(user));

        when(user.getSaldo())
                .thenReturn(saldo);

        when(saldo.getSaldoAtual()).thenReturn(100.0);
        when(saldo.getSaldoSaida()).thenReturn(0.0);

        when(extratoRepository.findByNomeAndUserOrderByDateDesc(
                anyString(), any(Users.class)))
                .thenReturn(List.of(extrato));

        when(extrato.getSaldo())
                .thenReturn(saldo);

        // Cria uma operação com a data atual.
        OperacaoDTO dto = new OperacaoDTO(
                "Aluguel",
                "Pagamento do aluguel",
                50.0,
                LocalDate.now().format(
                        DateTimeFormatter.ofPattern("dd-MM-yyyy")
                ),
                null,
                Tipo.SAIDA
        );

        // Executa o cadastro.
        operacaoService.createOperacao(jwt, dto);

        // Verifica se os caches foram invalidados.
        assertNull(cacheManager.getCache("operacoes").get(chave));

        assertNull(cacheManager.getCache("operacoesPorNome")
                .get("1:Aluguel:Janeiro / 2026"));

        assertNull(cacheManager.getCache("extratos").get("1"));

        assertNull(cacheManager.getCache("extratosPorNome")
                .get("1:Janeiro / 2026"));

        assertNull(cacheManager.getCache("dashboard").get("1"));

        verify(operacaoRepository, times(1))
                .save(any(Operacao.class));
    }
}
