package com.example.demo.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dao.CustomerRepository;
import com.example.demo.model.Customer;
import com.example.demo.model.Role;

@Component
public class AdminBootstrapRunner implements CommandLineRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

	private final CustomerRepository customerRepository;
	private final PasswordEncoder passwordEncoder;
	private final boolean bootstrapEnabled;
	private final String adminName;
	private final String adminEmail;
	private final String adminMobile;
	private final String adminPassword;

	public AdminBootstrapRunner(
			CustomerRepository customerRepository,
			PasswordEncoder passwordEncoder,
			@Value("${app.admin.bootstrap.enabled:false}") boolean bootstrapEnabled,
			@Value("${app.admin.bootstrap.name:System Admin}") String adminName,
			@Value("${app.admin.bootstrap.email:}") String adminEmail,
			@Value("${app.admin.bootstrap.mobile:}") String adminMobile,
			@Value("${app.admin.bootstrap.password:}") String adminPassword) {
		this.customerRepository = customerRepository;
		this.passwordEncoder = passwordEncoder;
		this.bootstrapEnabled = bootstrapEnabled;
		this.adminName = adminName;
		this.adminMobile = adminMobile;
		this.adminEmail = adminEmail;
		this.adminPassword = adminPassword;
	}

	@Override
	@Transactional
	public void run(String... args) {
		List<Customer> legacyCustomers = customerRepository.findByRoleIsNull();
		if (!legacyCustomers.isEmpty()) {
			legacyCustomers.forEach(c -> c.setRole(Role.CUSTOMER));
			customerRepository.saveAll(legacyCustomers);
			log.info("Backfilled CUSTOMER role on {} legacy customer rows", legacyCustomers.size());
		}

		if (bootstrapEnabled && !customerRepository.existsByRole(Role.ADMIN)) {
			if (adminEmail == null || adminEmail.isBlank()
					|| adminMobile == null || adminMobile.isBlank()
					|| adminPassword == null || adminPassword.isBlank()) {
				throw new IllegalStateException(
						"ADMIN_BOOTSTRAP_EMAIL, ADMIN_BOOTSTRAP_MOBILE, and ADMIN_BOOTSTRAP_PASSWORD must be configured when ADMIN_BOOTSTRAP_ENABLED=true");
			}
			if (adminPassword.length() < 8) {
				throw new IllegalStateException(
						"ADMIN_BOOTSTRAP_PASSWORD must be at least 8 characters long");
			}
			String normalizedEmail = adminEmail.trim().toLowerCase();
			if (!customerRepository.existsByEmailIgnoreCase(normalizedEmail)) {
				Customer admin = new Customer();
				admin.setName(adminName);
				admin.setEmail(normalizedEmail);
				admin.setMobile(adminMobile.trim());
				admin.setPasswordHash(passwordEncoder.encode(adminPassword));
				admin.setRole(Role.ADMIN);
				customerRepository.save(admin);
				log.info("Bootstrapped initial ADMIN account: {}", normalizedEmail);
			}
		}
	}
}
