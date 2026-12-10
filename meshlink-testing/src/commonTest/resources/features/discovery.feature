Feature: Peer discovery

  Scenario: Nodes in the same mesh list each other as direct peers
    Given Alice and Bob are configured for the same mesh
    When the discovery nodes start
    Then Alice and Bob list each other as direct peers

  Scenario: Four nodes in the same mesh all list each other as direct peers
    Given four nodes are configured for the same mesh
    When the discovery nodes start
    Then each of the four nodes lists the other three as direct peers

  Scenario: Nodes in different meshes do not list each other
    Given Alice and Bob are configured for different meshes
    When the discovery nodes start
    Then neither node lists a peer

  Scenario: A node whose first scan fails finds its peer once it scans again
    Given Alice's radio refuses her first scan and Bob is in the same mesh
    When the discovery nodes run for 30 seconds
    Then Alice and Bob list each other as direct peers
    And both discovery nodes are running

  Scenario: A linked node keeps its link when a scan fails
    Given Alice and Bob are configured for the same mesh
    And the discovery nodes run for 20 seconds
    When Alice's radio reports a failed scan and 10 seconds pass
    Then Alice closed no link
    And Alice and Bob list each other as direct peers
    And both discovery nodes are running
