package br.edu.ucsal.clima.cadastro;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
  @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, JwtFilter jwtFilter) throws Exception {
    return http.csrf(csrf -> csrf.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .authorizeHttpRequests(a -> a.requestMatchers("/actuator/health").permitAll().anyRequest().authenticated())
      .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class).build();
  }
  @Bean SecretKey jwtKey(@Value("${app.security.jwt.secret}") String secret) { if (secret.getBytes(StandardCharsets.UTF_8).length < 32) throw new IllegalArgumentException("JWT_SECRET deve ter pelo menos 32 bytes"); return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); }

  static class JwtFilter extends OncePerRequestFilter {
    private final SecretKey key;
    private final NamedParameterJdbcTemplate db;
    JwtFilter(SecretKey key, NamedParameterJdbcTemplate db) { this.key = key; this.db = db; }
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws java.io.IOException, jakarta.servlet.ServletException {
      String header = request.getHeader("Authorization");
      if (header != null && header.startsWith("Bearer ")) try {
        var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(header.substring(7)).getPayload();
        if (claims.getExpiration().after(new Date())) {
          String email = claims.getSubject();
          var authorities = new java.util.ArrayList<SimpleGrantedAuthority>();
          authorities.add(new SimpleGrantedAuthority("ROLE_AUTHENTICATED"));
          for (var row : db.queryForList("SELECT p.nome FROM usuario u JOIN usuario_perfil up ON up.usuario_id=u.id JOIN perfil p ON p.id=up.perfil_id WHERE lower(u.email)=lower(:email) AND u.ativo", java.util.Map.of("email", email)))
            authorities.add(new SimpleGrantedAuthority("ROLE_" + row.get("nome")));
          var auth = new UsernamePasswordAuthenticationToken(email, null, authorities);
          org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
        }
      } catch (RuntimeException ignored) { }
      chain.doFilter(request, response);
    }
  }
}
