Feature: Link lifecycle

  Scenario: A peer leaves the list when it moves out of range
    Given Alice and Bob have a direct link
    When Bob moves out of range
    Then neither node lists the other as a peer

  Scenario: Peers reconnect when they come back into range
    Given Alice and Bob have a direct link
    And Bob is out of range
    When Bob returns within range
    Then Alice and Bob again list each other as direct peers

  Scenario: A transient central link loss reconnects without its observation
    Given Alice connected to Bob and cannot receive disconnect observations
    When the radio drops Alice's link transiently
    Then Alice and Bob again list each other as direct peers
    And Alice opens exactly one replacement link

  Scenario: A normal central link close does not cause a retry without its observation
    Given Alice connected to Bob and cannot receive disconnect observations
    When Alice's radio closes the link normally
    Then Alice does not open a replacement link

  Scenario Outline: A node refuses a peer that chose a protocol version it does not speak
    Given Alice is running in a <profile> mesh
    When a peer links to Alice choosing protocol version 2
    Then Alice closes the link with UNSUPPORTED_VERSION and reports that the peer offered version 2
    And Alice lists no peers

    Examples:
      | profile   |
      | unsecured |
      | classical |
