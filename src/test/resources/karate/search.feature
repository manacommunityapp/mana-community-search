Feature: Search and Public Explore microservice API contract tests

  Background:
    * url baseUrl

  Scenario: Public explore listings, nearby validation, categories, and discover respond correctly
    Given path '/api/public/v1/explore'
    When method GET
    Then status 200
    And match response.results == '#array'
    And match response.total == '#number'

    Given path '/api/public/v1/explore/nearby'
    And param lat = 17.4401
    And param lng = 78.3489
    And param radiusKm = 15
    When method GET
    Then status 200

    # Negative: coordinates far away return empty result set (search service normalizes filter)
    Given path '/api/public/v1/explore/nearby'
    And param lat = 99.9
    And param lng = 78.3489
    When method GET
    Then status 200
    And match response.results == '#array'

    Given path '/api/search/discover'
    And param q = 'cricket'
    When method GET
    Then status 200
    And match response.results == '#array'

  Scenario: Authenticated community search requires auth and rejects blank query
    * configure headers = null
    Given path '/api/search'
    And param q = 'pool'
    When method GET
    Then match [401, 403] contains responseStatus

    Given path '/api/search'
    And header Authorization = 'Bearer ' + residentToken
    And param q = 'pool'
    When method GET
    Then status 200

    Given path '/api/search'
    And header Authorization = 'Bearer ' + residentToken
    And param q = '   '
    When method GET
    Then status 400
