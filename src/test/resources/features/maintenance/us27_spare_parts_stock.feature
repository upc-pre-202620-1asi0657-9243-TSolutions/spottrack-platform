@US27 @maintenance @wip
Feature: Automated spare parts stock management
  As an administrator
  I want to control the inventory of key parts and receive restock alerts
  So that technicians always have supplies available

  Scenario: Inventory deduction
    Given a technician repairs an equipment using a specific spare part
    When the technician registers the part usage in the ticket
    Then the system deducts one unit from the branch spare parts inventory

  Scenario: Restock alert
    Given a critical spare part inventory is deducted due to usage
    When the inventory reaches the minimum safety level
    Then the system sends a restock alert to the purchasing department

  # The scenarios below pin the decisions taken when US27 was implemented (docs/spare-parts-stock-policy.md).
  # There is no purchasing role: the restock alert reaches the gym administrator through the alert center.

  Scenario: Usage is rejected when there is not enough stock
    Given a spare part with 1 unit in stock
    When the technician registers a usage of 2 units
    Then the system rejects the usage with a conflict
    And the stock and the movement history stay unchanged

  Scenario: Usage is only allowed while the ticket is in progress
    Given a ticket that is not in progress
    When the technician registers the part usage in the ticket
    Then the system rejects the usage because the ticket is not in progress

  Scenario: A part from another branch cannot be used
    Given a spare part that belongs to another branch than the ticket's equipment
    When the technician registers the part usage in the ticket
    Then the system rejects the usage and the stock stays unchanged

  Scenario: The restock alert fires once while the stock stays at or below the minimum
    Given a spare part whose stock is one unit above the minimum
    When the technician uses units until the stock is at the minimum and then once more
    Then the administrator receives a single restock alert naming the part and the branch

  Scenario: A restock above the minimum re-arms the alert
    Given a spare part that already raised its restock alert
    When the administrator restocks it above the minimum and a later usage brings it back to the minimum
    Then the administrator receives a new restock alert

  Scenario: A failed alert does not undo the usage and is retried
    Given the restock alert cannot be created when the stock reaches the minimum
    When the technician registers the part usage in the ticket
    Then the usage and the deduction stay registered
    And the part is not marked as alerted
    And the next usage tries to create the alert again while the stock is at or below the minimum

  Scenario: Concurrent usages never take more units than the stock holds
    Given a spare part with 10 units in stock
    When 30 technicians register a usage of one unit at the same time
    Then exactly 10 usages succeed and the rest are rejected with a conflict
    And the stock is 0 and never negative
