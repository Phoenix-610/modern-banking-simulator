import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.*;

// Manages accounts and their operations
class AccountManager {
    private ConcurrentHashMap<Long, AccountDetails> accountRegistry; // Stores account details
    private AtomicLong accountCounter; // Counter for generating unique account numbers

    public AccountManager() {
        accountRegistry = new ConcurrentHashMap<>();
        accountCounter = new AtomicLong(1000_000_000L); // Initial account number
    }

    // Inner class to hold account details
    private static class AccountDetails {
        private final AtomicLong balance; // Account balance
        private final long accountNumber; // Account number
        private final ReentrantLock accessLock; // Lock for thread-safe operations

        public AccountDetails(long initialBalance, long accountNum) {
            this.balance = new AtomicLong(initialBalance);
            this.accountNumber = accountNum;
            this.accessLock = new ReentrantLock();
        }
    }

    // Generates a unique account number based on branch ID
    public long generateUniqueAccountNumber(int branchId) {
        return branchId * 1000_000_000L + accountCounter.incrementAndGet();
    }

    // Creates a new account with an initial balance
    public boolean createAccount(long initialBalance, long accountNumber) {
        return accountRegistry.putIfAbsent(accountNumber, 
            new AccountDetails(initialBalance, accountNumber)) == null;
    }

    // Retrieves the balance of a given account
    public long retrieveBalance(long accountNumber) {
        AccountDetails details = accountRegistry.get(accountNumber);
        if (details == null) return -1;
        
        details.accessLock.lock();
        try {
            return details.balance.get();
        } finally {
            details.accessLock.unlock();
        }
    }

    // Performs a deposit operation on an account
    public boolean performDeposit(long accountNumber, long amount) {
        AccountDetails details = accountRegistry.get(accountNumber);
        if (details == null) return false;
        
        details.accessLock.lock();
        try {
            details.balance.addAndGet(amount);
            return true;
        } finally {
            details.accessLock.unlock();
        }
    }

    // Performs a withdrawal operation on an account
    public boolean performWithdrawal(long accountNumber, long amount) {
        AccountDetails details = accountRegistry.get(accountNumber);
        if (details == null) return false;
        
        details.accessLock.lock();
        try {
            long currentBalance = details.balance.get();
            if (currentBalance >= amount) {
                details.balance.addAndGet(-amount);
                return true;
            }
            return false;
        } finally {
            details.accessLock.unlock();
        }
    }

    // Transfers funds between two accounts
    public boolean transferFunds(long sourceAccount, long destAccount, long amount) {
        long[] accounts = new long[]{sourceAccount, destAccount};
        Arrays.sort(accounts); // Sort to avoid deadlock

        AccountDetails source = accountRegistry.get(accounts[0]);
        AccountDetails dest = accountRegistry.get(accounts[1]);

        if (source == null || dest == null) return false;

        source.accessLock.lock();
        try {
            dest.accessLock.lock();
            try {
                long sourceBalance = source.balance.get();
                if (sourceBalance >= amount) {
                    source.balance.addAndGet(-amount);
                    dest.balance.addAndGet(amount);
                    return true;
                }
                return false;
            } finally {
                dest.accessLock.unlock();
            }
        } finally {
            source.accessLock.unlock();
        }
    }

    // Removes an account from the registry
    public boolean removeAccount(long accountNumber) {
        return accountRegistry.remove(accountNumber) != null;
    }

    // Transfers an account to a new account number
    public boolean transferAccount(long sourceAccount, long destAccount) {
        AccountDetails source = accountRegistry.get(sourceAccount);
        if (source == null) return false;

        source.accessLock.lock();
        try {
            long balance = source.balance.get();
            if (removeAccount(sourceAccount)) {
                return createAccount(balance, destAccount);
            }
            return false;
        } finally {
            source.accessLock.unlock();
        }
    }
}

// Tracks transaction metrics
class TransactionMetrics {
    private final AtomicLong[] transactionCounters; // Counters for different transaction types

    public TransactionMetrics() {
        transactionCounters = new AtomicLong[7];
        for (int i = 0; i < transactionCounters.length; i++) {
            transactionCounters[i] = new AtomicLong(0);
        }
    }

    // Records a transaction of a specific type
    public void recordTransaction(int type) {
        transactionCounters[type].incrementAndGet();
    }

    // Retrieves the metrics for all transaction types
    public long[] getMetrics() {
        return Arrays.stream(transactionCounters)
                     .mapToLong(AtomicLong::get)
                     .toArray();
    }
}

// Main class for the banking system simulation
public class ModernBankingSystem {
    private static final int NUM_BRANCHES = 10; // Number of branches
    private static final int USERS_PER_BRANCH = 10_000; // Users per branch
    private static final int TRANSACTION_VOLUME = 1_000_000; // Total transactions

    // Transaction Type Constants
    private static final int BALANCE_CHECK = 0;
    private static final int DEPOSIT = 1;
    private static final int WITHDRAWAL = 2;
    private static final int TRANSFER = 3;
    private static final int ADD_CUSTOMER = 4;
    private static final int DELETE_CUSTOMER = 5;
    private static final int TRANSFER_CUSTOMER = 6;

    public static void main(String[] args) {
        AccountManager accountManager = new AccountManager();
        TransactionMetrics metrics = new TransactionMetrics();
        Random randomGenerator = new Random();

        // Branch and Account Initialization
        List<List<Long>> branchAccounts = initializeBranches(accountManager);

        // Concurrent Execution Setup
        ExecutorService[] branchExecutors = new ExecutorService[NUM_BRANCHES];
        for (int i = 0; i < NUM_BRANCHES; i++) {
            branchExecutors[i] = Executors.newFixedThreadPool(10);
        }

        // Transaction Simulation
        long startTime = System.nanoTime();
        simulateTransactions(accountManager, metrics, 
                             randomGenerator, branchAccounts, branchExecutors);

        // Shutdown and Cleanup
        shutdownExecutors(branchExecutors);

        // Performance Reporting
        long duration = (System.nanoTime() - startTime) / 1_000_000_000;
        reportTransactionMetrics(metrics, duration);
    }

    // Initializes branches with accounts
    private static List<List<Long>> initializeBranches(AccountManager accountManager) {
        List<List<Long>> branchAccounts = new ArrayList<>();
        Random rand = new Random();

        for (int branch = 0; branch < NUM_BRANCHES; branch++) {
            List<Long> accounts = new ArrayList<>();
            for (int user = 0; user < USERS_PER_BRANCH; user++) {
                long accountNumber = accountManager.generateUniqueAccountNumber(branch);
                long initialBalance = rand.nextInt(2000);
                accountManager.createAccount(initialBalance, accountNumber);
                accounts.add(accountNumber);
            }
            branchAccounts.add(accounts);
        }

        return branchAccounts;
    }

    // Simulates transactions across branches
    private static void simulateTransactions(AccountManager accountManager, 
                                             TransactionMetrics metrics,
                                             Random rand, 
                                             List<List<Long>> branchAccounts,
                                             ExecutorService[] branchExecutors) {
        long counter = 10000;

        for (int i = 0; i < TRANSACTION_VOLUME; i++) {
            double sample = rand.nextDouble();

            // Balance Check (0.3)
            if (sample <= 0.3) {
                int branchId = rand.nextInt(NUM_BRANCHES);
                List<Long> branch = branchAccounts.get(branchId);
                long accountNumber = branch.get(rand.nextInt(branch.size()));

                branchExecutors[branchId].submit(() -> {
                    accountManager.retrieveBalance(accountNumber);
                    metrics.recordTransaction(BALANCE_CHECK);
                });
            }
            // Cash Deposit (0.23)
            else if (sample <= 0.53) {
                int branchId = rand.nextInt(NUM_BRANCHES);
                List<Long> branch = branchAccounts.get(branchId);
                long accountNumber = branch.get(rand.nextInt(branch.size()));
                long amount = rand.nextInt(100);

                branchExecutors[branchId].submit(() -> {
                    accountManager.performDeposit(accountNumber, amount);
                    metrics.recordTransaction(DEPOSIT);
                });
            }
            // Cash Withdrawal (0.23)
            else if (sample <= 0.76) {
                int branchId = rand.nextInt(NUM_BRANCHES);
                List<Long> branch = branchAccounts.get(branchId);
                long accountNumber = branch.get(rand.nextInt(branch.size()));
                long amount = rand.nextInt(100);

                branchExecutors[branchId].submit(() -> {
                    accountManager.performWithdrawal(accountNumber, amount);
                    metrics.recordTransaction(WITHDRAWAL);
                });
            }
            // Money Transfer (0.23)
            else if (sample <= 0.99) {
                int sourceBranchId = rand.nextInt(NUM_BRANCHES);
                int destBranchId = rand.nextInt(NUM_BRANCHES);
                long amount = rand.nextInt(100);

                List<Long> sourceBranch = branchAccounts.get(sourceBranchId);
                List<Long> destBranch = branchAccounts.get(destBranchId);
                
                long sourceAccount = sourceBranch.get(rand.nextInt(sourceBranch.size()));
                long destAccount = destBranch.get(rand.nextInt(destBranch.size()));

                branchExecutors[sourceBranchId].submit(() -> {
                    accountManager.transferFunds(sourceAccount, destAccount, amount);
                    metrics.recordTransaction(TRANSFER);
                });
            }
            // Add Customer (0.003)
            else if (sample <= 0.993) {
                int branchId = rand.nextInt(NUM_BRANCHES);
                long amount = rand.nextInt(100);

                long newAccountNumber = accountManager.generateUniqueAccountNumber(branchId);
                branchAccounts.get(branchId).add(newAccountNumber);

                branchExecutors[branchId].submit(() -> {
                    accountManager.createAccount(amount, newAccountNumber);
                    metrics.recordTransaction(ADD_CUSTOMER);
                });
            }
            // Delete Customer (0.003)
            else if (sample <= 0.996) {
                int branchId = rand.nextInt(NUM_BRANCHES);
                List<Long> branch = branchAccounts.get(branchId);
                long accountToRemove = branch.get(rand.nextInt(branch.size()));

                branch.remove(accountToRemove);

                branchExecutors[branchId].submit(() -> {
                    accountManager.removeAccount(accountToRemove);
                    metrics.recordTransaction(DELETE_CUSTOMER);
                });
            }
            // Transfer Customer (0.004)
            else {
                int sourceBranchId = rand.nextInt(NUM_BRANCHES);
                int destBranchId = rand.nextInt(NUM_BRANCHES);

                List<Long> sourceBranch = branchAccounts.get(sourceBranchId);
                long sourceAccount = sourceBranch.get(rand.nextInt(sourceBranch.size()));

                sourceBranch.remove(sourceAccount);

                long newAccountNumber = accountManager.generateUniqueAccountNumber(destBranchId);
                branchAccounts.get(destBranchId).add(newAccountNumber);

                branchExecutors[sourceBranchId].submit(() -> {
                    accountManager.transferAccount(sourceAccount, newAccountNumber);
                    metrics.recordTransaction(TRANSFER_CUSTOMER);
                });
            }
        }
    }

    // Shuts down all executor services
    private static void shutdownExecutors(ExecutorService[] executors) {
        for (ExecutorService executor : executors) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                executor.shutdownNow();
            }
        }
    }

    // Reports the transaction metrics and duration
    private static void reportTransactionMetrics(TransactionMetrics metrics, long duration) {
        long[] transactionCounts = metrics.getMetrics();

        System.out.println("\nTransaction Statistics:");
        System.out.println("Total Balance Checks: " + transactionCounts[BALANCE_CHECK]);
        System.out.println("Total Deposits: " + transactionCounts[DEPOSIT]);
        System.out.println("Total Withdrawals: " + transactionCounts[WITHDRAWAL]);
        System.out.println("Total Transfers: " + transactionCounts[TRANSFER]);
        System.out.println("Total Add Customers: " + transactionCounts[ADD_CUSTOMER]);
        System.out.println("Total Delete Customers: " + transactionCounts[DELETE_CUSTOMER]);
        System.out.println("Total Transfer Customers: " + transactionCounts[TRANSFER_CUSTOMER]);
        System.out.println("Duration: " + duration + " seconds");
    }
}