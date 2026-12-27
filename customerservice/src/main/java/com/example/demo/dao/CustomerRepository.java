package com.example.demo.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.demo.model.Customer;
import com.example.demo.model.Role;

public interface CustomerRepository extends JpaRepository<Customer, Integer> {
	Optional<Customer> findFirstByEmailIgnoreCase(String email);
	boolean existsByEmailIgnoreCase(String email);
	boolean existsByRole(Role role);
	List<Customer> findByRoleIsNull();
}
