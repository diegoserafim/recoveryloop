package app.recovery.loop.api.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

	private static final String API_KEY_HEADER = "X-RecoveryLoop-Api-Key";
	private static final String INGEST_PATH_PREFIX = "/api/v1/ingest";

	private final SecurityProperties securityProperties;

	ApiKeyAuthenticationFilter(SecurityProperties securityProperties) {
		this.securityProperties = securityProperties;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith(INGEST_PATH_PREFIX);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		String configuredApiKey = securityProperties.ingestion().apiKey();
		String providedApiKey = request.getHeader(API_KEY_HEADER);

		if (!apiKeyMatches(configuredApiKey, providedApiKey)) {
			response.setStatus(HttpStatus.UNAUTHORIZED.value());
			response.setHeader(HttpHeaders.CONTENT_TYPE, "application/json");
			response.getWriter().write("{\"error\":\"invalid_api_key\"}");
			return;
		}

		filterChain.doFilter(request, response);
	}

	private boolean apiKeyMatches(String configuredApiKey, String providedApiKey) {
		if (configuredApiKey == null || configuredApiKey.isBlank() || providedApiKey == null) {
			return false;
		}

		byte[] configured = configuredApiKey.getBytes(StandardCharsets.UTF_8);
		byte[] provided = providedApiKey.getBytes(StandardCharsets.UTF_8);
		return MessageDigest.isEqual(configured, provided);
	}
}
