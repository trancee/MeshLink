Feature: Large messages

  A message of up to 131,072 bytes crosses a link as a stream of fragments. Each end of a link grants
  the other credits for the records it may write, so neither end's own messages delay the credits it
  owes its peer.

  Scenario: Two linked peers sending each other their largest message at once both receive it
    Given Alice and Bob are running in a classical mesh on a slow link
    And Alice and Bob are collecting received messages
    When Alice and Bob each send the other 131072 bytes at once
    Then Alice and Bob each receive the other's 131072 bytes once
    And both messages are Delivered
